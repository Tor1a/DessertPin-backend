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

## Docker가 원격일 때

`DOCKER_HOST`가 다른 컴퓨터를 가리키면 PostgreSQL 포트(5433)는 localhost가 아니라 그 Docker 호스트에 열린다. 이 경우 `.env`의 `DB_URL`을 그 호스트 주소로 바꾼다. Testcontainers 테스트도 닿을 수 있는 Docker 데몬이 있어야 한다.

## 테스트

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 21) ./gradlew test   # Testcontainers PostgreSQL을 쓰므로 Docker가 필요하다
```

두 서버를 함께 띄운 전체 흐름 확인은 프런트엔드 저장소의 `scripts/smoke.sh`로 한다.

## API

| 메서드와 경로 | 설명 |
|---|---|
| `GET /api/admin/csrf` | CSRF 토큰 쿠키(`XSRF-TOKEN`) 발급 |
| `POST /api/admin/login`, `POST /api/admin/logout` | 관리자 로그인, 로그아웃 |
| `GET /api/admin/me` | 로그인 상태 확인 |
| `GET /api/admin/menus`, `POST /api/admin/menus` | 메뉴 목록, 등록 |
| `PATCH /api/admin/menus/{id}/status` | 메뉴 상태 변경 |
| `GET /api/admin/areas`, `POST /api/admin/areas` | 상권 목록, 등록 |
| `GET /api/admin/stores`, `POST /api/admin/stores` | 매장 목록, 등록 |
| `PATCH /api/admin/stores/{id}` | 매장 수정(유형, 조사 주기, 상태, 공개 여부, 상권 등) |
| `GET /api/admin/survey[?areaId=]` | 조사 표: 메뉴 열, 개인 매장 행(미조사 먼저, 그다음 조사가 급한 순) |
| `POST /api/admin/stores/{storeId}/checks` | 매장 한 곳의 조사 저장(`sessionId`로 중복 전송 방지) |
| `PATCH /api/admin/store-menus/{id}/hidden` | 판매처를 운영자가 내리거나(`hidden: true`) 다시 올림 |
| `GET /api/public/menus[?status=]` | 공개 메뉴 목록 |
| `GET /api/public/menus/{slug}` | 공개 메뉴 한 건 |

변경 요청에는 `X-XSRF-TOKEN` 헤더가 필요하다. 오류 응답은 `{code, message}` 형식이다.
