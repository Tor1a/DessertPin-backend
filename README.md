# 디저트핀 백엔드

디저트핀의 API 서버다. 관리자 로그인, 메뉴 등록과 상태 변경, 공개 메뉴 조회를 맡고, 공개 내용이 바뀌면 프런트엔드에 페이지 재생성을 요청한다.

- Spring Boot 4.2.1, Gradle 9.9.4, Java 21
- PostgreSQL 17 (Docker), Flyway, Spring Data JPA
- 포트 8081 (8080은 다른 프로젝트가 쓰므로 쓰지 않는다)

화면은 별도의 프런트엔드 저장소에 있다. 브라우저는 프런트엔드(3000)만 호출하고, 프런트엔드가 `/api/*`를 이 서버로 넘긴다.

## 필요한 도구

- Java 21 (기본 JDK가 다른 버전이면 `JAVA_HOME=$(/usr/libexec/java_home -v 21)`로 지정)
- Docker (PostgreSQL과 Testcontainers 테스트용)

## .env 준비

```bash
cp .env.example .env     # .env는 git에 올라가지 않는다
```

`.env`에서 채울 값:

- `REVALIDATE_SECRET`: 임의의 긴 문자열 (`openssl rand -hex 24`). 프런트엔드의 `.env`와 같은 값을 쓴다.
- `ADMIN_PASSWORD_HASH`: 관리자 비밀번호의 bcrypt 해시.

```bash
htpasswd -bnBC 10 "" '내비밀번호' | tr -d ':\n'
```

`$2y$...` 형태로 나오며 Spring이 그대로 받는다.

**bcrypt 해시에는 `$`가 있으므로 `.env`에서 반드시 작은따옴표로 감싼다.** 그렇지 않으면 `source`할 때 셸이 `$`를 변수로 풀어 해시가 깨진다.

```bash
ADMIN_PASSWORD_HASH='$2y$10$....'
```

선택 값(`.env.example`에 있다):

| 환경 변수 | 설명 |
|---|---|
| `NAVER_API_HUB_CLIENT_ID`, `NAVER_API_HUB_CLIENT_SECRET` | 네이버 API HUB 검색어 트렌드 인증 정보. 비워 두면 서버는 정상 기동하고 검색 추이 조회만 꺼진다. |
| `TREND_SCHEDULE_ENABLED` | 검색 추이 예약 작업 실행 여부. 기본 `true`. `false`면 예약 실행만 끈다. |

**`.env`에는 실제 비밀값이 들어 있다. 다른 사람과 공유하거나 커밋하지 않는다.**

서버는 dotenv를 쓰지 않는다. 실행 전에 셸에서 `.env`를 읽어 환경변수로 올린다.

```bash
set -a; source .env; set +a
```

## 실행

```bash
docker compose up -d          # PostgreSQL (5433)
set -a; source .env; set +a
./gradlew bootRun
```

- 관리자 세션은 서버 인스턴스 하나의 메모리에 저장된다. 서버를 재시작하면 관리자가 로그아웃되므로 다시 로그인해야 한다.
- 프런트엔드가 꺼져 있어도 관리자 API는 정상 응답한다. 재생성 호출은 3회 시도한 뒤 로그에 `페이지 재생성 호출 실패`를 남기고, 공개 페이지는 프런트엔드의 다음 시간 기반 재검증 때 갱신된다.
- 재생성 경로는 홈(`/`), 메뉴 페이지(`/menus/{slug}`), 상권 × 메뉴 페이지(`/{areaSlug}/{menuSlug}`)다. 상권 × 메뉴 경로는 그 메뉴의 판매 관계(숨김·종료 포함)가 있는 매장의 모든 상권을 넣는다. 경로는 중복을 빼고 50개씩 나눠 요청하며, 묶음마다 따로 3회 시도한다.

## Docker가 원격일 때

`DOCKER_HOST`가 다른 컴퓨터를 가리키면 PostgreSQL 포트(5433)는 localhost가 아니라 그 Docker 호스트에 열린다. 이 경우 `.env`의 `DB_URL`을 그 호스트 주소로 바꾼다. Testcontainers 테스트도 닿을 수 있는 Docker 데몬이 있어야 한다.

## 테스트

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./gradlew test   # Testcontainers PostgreSQL을 쓰므로 Docker가 필요하다
```

두 서버를 함께 띄운 전체 흐름 확인은 프런트엔드 저장소의 `scripts/smoke.sh`로 한다.

## 배포

운영에서는 프런트엔드 앞에 `X-Forwarded-For`를 덧붙이거나 덮어쓰는 엣지 프록시를 반드시 둔다(nginx 예: `proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;`).

제보와 동네 조사 요청의 접속 주소별 한도(각각 1시간 10건)는 바로 연결한 상대가 루프백·사설 주소이면 `X-Forwarded-For`의 맨 오른쪽 값을 센다. 프런트엔드(Next)의 `/api/*` 넘기기는 이 값을 덧붙이지 않으므로, 프록시가 없으면 요청자가 헤더를 꾸며 한도를 피할 수 있다.

## API

| 메서드와 경로 | 설명 |
|---|---|
| `GET /api/admin/csrf` | CSRF 토큰 쿠키(`XSRF-TOKEN`) 발급 |
| `POST /api/admin/login`, `POST /api/admin/logout` | 관리자 로그인, 로그아웃 |
| `GET /api/admin/me` | 로그인 상태 확인 |
| `GET /api/admin/menus`, `POST /api/admin/menus` | 메뉴 목록, 등록 |
| `GET /api/admin/menus/{id}` | 메뉴 상세: 메뉴, 표기·관련 브랜드, 신호. 신호마다 판정(인정·만료·중복)과 만료 시각 |
| `PATCH /api/admin/menus/{id}` | 메뉴 이름·slug 수정(공개 중이면 이전·새 주소 재생성 요청) |
| `PATCH /api/admin/menus/{id}/status` | 메뉴 상태 변경. 후보 → 유행은 서로 독립된 신호 2종 이상이어야 하며, 모자라면 409 `INSUFFICIENT_SIGNALS`. 만료(공급 60일, 그 밖 30일)·중복 신호는 세지 않는다 |
| `GET /api/admin/menus/{id}/terms`, `POST /api/admin/menus/{id}/terms` | 메뉴의 표기 변형·관련 브랜드 목록, 등록 |
| `DELETE /api/admin/menus/{id}/terms/{termId}` | 표기 변형·관련 브랜드 삭제 |
| `POST /api/admin/menus/{id}/signals`, `DELETE /api/admin/menus/{id}/signals/{signalId}` | 유행 판정 근거(신호) 기록, 삭제. 같은 근거(출처·게시물·같은 집계 날짜)는 409 `DUPLICATE_SIGNAL` |
| `POST /api/admin/menus/{id}/trend/refresh` | 검색 추이를 지금 조회해 최신 결과를 저장하고 급상승이면 신호를 기록. 오류: 503 `TREND_SOURCE_UNAVAILABLE`(키 없음), 503 `TREND_RATE_LIMITED`(호출 한도 초과), 503 `TREND_SOURCE_AUTH_FAILED`(API 키가 올바르지 않음, 401/403), 502 `TREND_SOURCE_FAILED`(조회 실패), 404 메뉴 없음 |
| `DELETE /api/admin/menus/{id}` | 후보 메뉴 삭제(조사 기록·판매 관계·신호·표기 포함). 그 밖의 상태는 409 `MENU_NOT_DELETABLE` |
| `GET /api/admin/areas`, `POST /api/admin/areas` | 상권 목록, 등록. 예약어(admin, api, internal, menus, search, _next, explore)는 400 |
| `DELETE /api/admin/areas/{id}` | 빈 상권 삭제. 속한 매장이나 도착 알림 신청이 있으면 409 `AREA_IN_USE`. 검색 기록은 남기고 상권만 비운다 |
| `GET /api/admin/stores`, `POST /api/admin/stores` | 매장 목록, 등록 |
| `PATCH /api/admin/stores/{id}` | 매장 수정(유형, 조사 주기, 상태, 공개 여부, 상권 등). 조사 주기 말고 공개 화면에 영향을 주는 값이 실제로 바뀌면 재생성 요청 |
| `DELETE /api/admin/stores/{id}` | 한 번도 공개하지 않은 매장만 삭제(조사 기록·판매 관계·상권 연결 포함). 공개했거나 공개한 적이 있으면 409 `STORE_NOT_DELETABLE` |
| `GET /api/admin/survey[?areaId=&due=]` | 조사 표: 메뉴 열, 개인 매장·체인 지점 행(재확인 요청 먼저, 그다음 미조사·조사가 급한 순). `due=true`면 할 일 매장만: 최근 14일 안에 자동으로 숨긴 유행 메뉴 판매 기록이 있고 그 뒤 조사하지 않은 매장(`AUTO_HIDDEN`), 제보 재확인 요청이 있는 매장(`REPORT`), 조사 주기 `FREQUENT`이고 기한이 지난 매장(`FREQUENT`). 행의 `todoReasons`에 까닭을, 판매 기록의 `verifiedBy`(`MANUAL`·`AUTO`)에 마지막 확인 출처를 담는다. `counts`(미조사·기한 지남·전체·할 일)는 항상 거르기 전 기준 |
| `GET /api/admin/dashboard` | 관리자 홈: 조사 할 일(`survey.todo`, 상위 5곳), 승격·후보·검색어·재확인·제보 요약, 블로그 자동 재확인 마지막 실행(`blogRecheck`, 기록이 없으면 null) |
| `POST /api/admin/stores/{storeId}/checks` | 매장 한 곳의 조사 저장(`sessionId`로 중복 전송 방지). 항목의 `newLaunch`는 그 매장에 판매 기록이 없는 메뉴를 처음 등재하는 `FOUND`에만 쓸 수 있고 그 밖에는 400. 응답의 `supplySignals`는 새로 남긴 공급 신호 수 |
| `PATCH /api/admin/store-menus/{id}/hidden` | 판매처를 운영자가 내리거나(`hidden: true`) 다시 올림 |
| `GET /api/admin/discoveries` | 새로 발견된 후보 목록(최근 7일 건수 내림차순)과 마지막 실행 기록, 실행 중 여부 |
| `POST /api/admin/discoveries/run` | 후보 발견을 지금 실행(202). 이미 실행 중이면 409 `DISCOVERY_ALREADY_RUNNING` |
| `POST /api/admin/discoveries/{id}/register` | 후보를 새 후보 메뉴로 등록(`{name, slug}`, 201 `{menuId}`). 단어가 이름과 다르면 표기로도 추가한다 |
| `POST /api/admin/discoveries/{id}/merge` | 후보를 기존 메뉴의 표기로 추가(`{menuId}`, 200 `{menuId}`) |
| `POST /api/admin/discoveries/{id}/dismiss` | 후보 무시(204). 세 결정 모두 이미 결정된 후보면 409 `DISCOVERY_ALREADY_DECIDED`, 없는 후보면 404 `DISCOVERY_NOT_FOUND` |
| `POST /api/admin/blog-recheck/run` | 블로그 자동 재확인을 지금 실행(202). 이미 실행 중이면 409 `BLOG_RECHECK_RUNNING`, 하루 상한(`BLOG_RECHECK_DAILY_LIMIT`)이 0이면 400 `BLOG_RECHECK_DISABLED`. 매일 06:40(KST)에도 실행 |
| `GET /api/admin/blog-recheck/runs/latest` | 블로그 자동 재확인의 마지막 실행 기록(건수·검색 수·하루 상한·실행 중 여부). 기록이 없으면 204 |
| `GET /api/admin/searches/unmatched` | 최근 30일 결과 0건 검색어(최대 100개) |
| `GET /api/public/menus[?status=]` | 공개 메뉴 목록 |
| `GET /api/public/menus/{slug}` | 공개 메뉴 한 건 |
| `GET /api/public/home` | 홈: 유행 디저트 목록(`trending`: 공개 판매 매장이 많은 순, 같으면 유행 시작 최신순. 매장 수와 매장 주소로 나눈 지역(서울·경기 등)별 판매 상권 전부·상권 없는 매장 수), 새로 뜨는 메뉴(30일, 최대 10개), 상권별 새로 들어온 메뉴 타임라인(30일, 상권마다 20줄), 추적 중인 메뉴. 우리 동네에 새로 들어온 디저트는 매장 × 메뉴의 최초 공개(판매 줄 최초 등재·매장 최초 공개·메뉴 최초 공개 중 가장 늦은 값) 기준이며 숨김 해제·판매 재개·재공개·재유행은 신규로 치지 않는다 |
| `GET /api/public/updates?areas=&menus=&since=` | 관심 상권(1~5곳)·메뉴(0~20개, 없으면 전체)의 새 판매처. slug는 쉼표 구분. since(최대 90일 전) 이후 최초 공개된 것을 상권 × 메뉴 최신순 20줄로 주고, since가 없으면 items는 빈 배열. 판매 재개는 세지 않는다. 형식·개수 오류는 400 `VALIDATION_FAILED`, `Cache-Control: no-store` |
| `GET /api/public/menus/{slug}/places` | 메뉴의 공개 판매처 목록, 상권별 판매처 수, 체인 안내 |
| `GET /api/public/areas` | 모든 상권(`[{slug, name, region}]`, 이름순). `region`은 상권에 속한 매장 주소에서 가장 많은 지역(서울, 경기, 인천 등), 매장이 없으면 `기타` |
| `GET /api/public/areas/{areaSlug}/menus/{menuSlug}` | 상권 × 메뉴 판매처 목록. 없는 상권은 404 `AREA_NOT_FOUND`, 없거나 공개 페이지가 없는 메뉴는 404 `MENU_NOT_FOUND` |
| `GET /api/public/search?q=` | 메뉴 검색(정규화 2~30자, 결과 최대 20개). 검색어 기록은 시간당 2,000건까지 |
| `POST /api/public/reports` | 신규 판매처(`NEW_STORE`)·판매 종료(`ENDED`)·정보 수정(`CHANGE`) 제보 접수(로그인·CSRF 불필요). `CHANGE`는 `changeField`(`PRICE`·`DAYS`·`RESERVATION`·`OTHER`)가 꼭 있어야 하고 다른 종류에는 넣을 수 없으며, `ENDED`·`CHANGE`는 지금 그 메뉴를 공개 판매 중인 매장(`storeId`)만 받는다. 204. 도배로 보는 요청은 저장하지 않고 204, 값이 맞지 않거나 보관한 메뉴면 400 `VALIDATION_FAILED` |
| `POST /api/public/area-requests` | 판매처 없는 상권 × 메뉴의 조사 요청(`{visitorId, areaSlug, menuSlug}`, 로그인·CSRF 불필요). 형식 오류만 400 `VALIDATION_FAILED`, 나머지는 저장 여부와 상관없이 204. 한도: 방문자·상권 × 메뉴마다 30일 1건, 방문자당 24시간 10건, 접속 주소당 1시간 10건, 전체 시간당 300건. 요청은 395일 뒤 지운다 |
| `GET /api/public/areas/{slug}/stores` | 제보 폼에서 고를 상권의 공개 매장 목록(`[{id, name}]`) |
| `GET /api/admin/reports` | 검수할 제보 묶음(`pending`)과 처리한 묶음 최근 50개(`recent`). 항목의 `changeField`는 `CHANGE` 제보에만 있고 그 밖에는 null |
| `POST /api/admin/reports/decision` | 제보 묶음 승인·반려(`{key, action, reason?, storeId?}`). 승인해도 공개 정보는 바뀌지 않고 조사 재확인 대상만 남는다. 400 `STORE_REQUIRED`·`STORE_NOT_SURVEYABLE`(영업 중인 개인 매장·체인 지점이 아님)·`MENU_ARCHIVED`, 409 `ALREADY_DECIDED` |

변경 요청에는 `X-XSRF-TOKEN` 헤더가 필요하다. 오류 응답은 `{code, message}` 형식이다.

## 신호 판정

- 판정 결과는 신호마다 인정(`COUNTED`)·만료(`EXPIRED`)·중복(`DUPLICATE`) 중 하나다. 만료·중복 신호는 지우지 않고 판정에서만 뺀다.
- 조사에서 신규 출시를 확인하면 출처가 `store:{매장 id}`인 공급 신호를 만든다(메뉴마다 매장당 한 번). 점주 제출의 링크는 신호에 옮기지 않는다.
- 유효기간은 관찰 시각부터 공급 60일, 그 밖(외부 수요·내부 수요·관측)은 30일이며, 그 시각이 되면 만료다.
- 식별값: 공급·관측은 출처(앞의 `@`를 떼고 대소문자 무시)와 근거 게시물 주소(`www.`·`m.`, 추적 쿼리, 끝의 `/` 등 표기 차이 무시) 중 하나라도 같으면 같은 근거다. 수요는 종류·출처·관찰일(한국 시간)이 모두 같으면 같은 근거다.
- 식별값이 겹치면 먼저 관찰된 것이 원본이고 나머지는 중복이다. 원본이 만료돼도 중복이 그 자리를 이어받지 않는다.
- 공급·관측은 인정 2건 이상, 수요는 인정 1건 이상이면 그 종류를 인정하고, 인정 종류가 2개 이상이면 승격할 수 있다.

## 검색 추이

- 매일 06:10(한국 시간)에 후보·유행 중 메뉴의 최근 56일 네이버 검색 추이를 메뉴 id 순으로 조회한다. 메뉴 하나가 실패해도 나머지는 계속하고, 호출 한도(429)를 넘거나 키 오류(401/403)가 나면 그날 실행을 멈춘다. 어제 값이 아직 없으면 하루 앞당긴 창으로 판정한다.
- 급상승 규칙: 최근 7일 평균이 0보다 크고, 직전 28일 평균이 0이거나 그 2배 이상이면 급상승이다. 급상승이면 외부 수요 신호(출처 `naver-datalab`, 관찰 시각은 비교 구간 끝날(급상승 판정일)의 한국 자정)를 기록하며, 같은 메뉴의 직전 자동 신호와 관찰 시각이 28일 미만이면 다시 기록하지 않는다(기록 시각은 신호가 아니라 검색 추이 결과에 남기므로 운영자가 신호를 지워도 28일간 다시 쌓이지 않는다). 같은 기간 신호가 이미 있으면 기록하지 않는다. 자동 승격은 하지 않는다.
- API 키가 없으면 서버는 정상 기동하고 예약 작업은 조용히 건너뛰며, 관리자 [지금 조회]는 키가 없다는 오류를 돌려준다.
- 키는 네이버 클라우드 플랫폼 콘솔 → NAVER API HUB에서 발급한다.

## 후보 발견

- 매일 05:40(한국 시간)에 네이버 블로그 검색으로 디저트 관련 글 제목을 모아, 아직 메뉴가 아닌 새 단어를 찾는다. 같은 글은 여러 질의·여러 날에 나와도 건수를 한 번만 센다.
- 모은 단어는 로컬 LLM(Ollama)이 메뉴 이름인지 아닌지 분류한다. 네이버 수집이 실패해도 분류는 진행하고, Ollama가 꺼져 있어도 수집한 내용은 저장한다.
- 관리자 화면 목록에는 메뉴로 분류되고, 최근 7일(오늘 포함) 글이 `min-posts`건 이상이며, 아직 결정하지 않았고, 이미 등록된 메뉴 이름·별칭이 아닌 단어만 올라온다. 운영자는 [등록]·[별칭으로]·[무시] 중 하나를 고르고, 결정은 되돌릴 수 없다. 신호는 자동으로 기록하지 않는다.
- 예약 실행과 관리자 [지금 실행]은 같은 실행기를 쓰므로 동시에 둘이 돌지 않는다. 네이버 API 키(`NAVER_API_HUB_CLIENT_ID`·`NAVER_API_HUB_CLIENT_SECRET`)가 없으면 수집은 건너뛴다.
- 환경 변수(기본값은 `application.yml`):
  - `DISCOVERY_SCHEDULE_ENABLED`: 예약 실행 켜기(기본 `true`)
  - `DISCOVERY_MIN_POSTS`: 목록에 올리는 최소 글 건수(기본 8)
  - `OLLAMA_BASE_URL`: 분류에 쓸 Ollama 주소(비우면 분류를 건너뜀). 예: `http://<내부-주소>:11434`
  - `OLLAMA_MODEL`: 분류 모델 이름
- Ollama 주소는 내부 네트워크에서만 접근되는 주소를 쓴다. 인터넷에 공개된 주소를 넣지 않는다.
