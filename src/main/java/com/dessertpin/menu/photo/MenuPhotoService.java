package com.dessertpin.menu.photo;

import com.dessertpin.menu.Menu;
import com.dessertpin.menu.MenuNotFoundException;
import com.dessertpin.menu.MenuRepository;
import com.dessertpin.revalidate.PublicContentChangedEvent;
import com.dessertpin.revalidate.PublicPaths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MenuPhotoService {

	public static final int MAX_BYTES = 2 * 1024 * 1024;
	private static final int MAX_CREDIT = 40;

	/** 응답에 싣는 사진 주소와 출처. */
	public record PhotoView(String url, String credit) {
	}

	private final MenuRepository menus;
	private final MenuPhotoStore photos;
	private final PublicPaths publicPaths;
	private final ApplicationEventPublisher events;
	private final Clock clock;

	/** 내용 해시를 붙여, 사진이 바뀌면 주소도 바뀌게 한다(응답을 immutable로 캐시한다). */
	public static String publicUrl(String slug, String sha256) {
		return "/api/public/menus/" + slug + "/photo?v=" + sha256.substring(0, 12);
	}

	@Transactional
	public PhotoView upload(Integer menuId, byte[] bytes, String credit, boolean rightsConfirmed) {
		Menu menu = find(menuId);
		if (!rightsConfirmed) {
			throw new InvalidPhotoException("사진 사용 권한을 확인해 주세요");
		}
		String trimmed = credit == null ? "" : credit.strip();
		if (trimmed.isEmpty() || trimmed.length() > MAX_CREDIT) {
			throw new InvalidPhotoException("사진 출처는 1~40자로 적어 주세요");
		}
		if (bytes.length > MAX_BYTES) {
			throw new InvalidPhotoException(InvalidPhotoException.TOO_LARGE);
		}
		String contentType = ImageType.detect(bytes)
				.orElseThrow(() -> new InvalidPhotoException("사진은 JPG, PNG, WebP 파일만 올릴 수 있습니다"));
		String sha256 = sha256(bytes);
		photos.upsert(menuId, contentType, bytes, sha256, trimmed, Instant.now(clock));
		revalidate(menu);
		return new PhotoView(publicUrl(menu.getSlug(), sha256), trimmed);
	}

	@Transactional
	public void delete(Integer menuId) {
		Menu menu = find(menuId);
		if (photos.delete(menuId)) {
			revalidate(menu);
		}
	}

	/** 후보 메뉴의 사진은 공개하지 않는다. */
	public MenuPhotoStore.PhotoBytes publicPhoto(String slug) {
		return menus.findBySlug(slug)
				.filter(menu -> menu.getStatus().hasPublicPage())
				.flatMap(menu -> photos.findBytes(menu.getId()))
				.orElseThrow(() -> new MenuNotFoundException(slug));
	}

	private Menu find(Integer menuId) {
		return menus.findById(menuId).orElseThrow(() -> new MenuNotFoundException(menuId));
	}

	/** 공개 페이지가 없는 후보 메뉴는 다시 만들 화면이 없다. */
	private void revalidate(Menu menu) {
		if (!menu.getStatus().hasPublicPage()) {
			return;
		}
		events.publishEvent(new PublicContentChangedEvent(publicPaths.forMenus(List.of(menu))));
	}

	private static String sha256(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
