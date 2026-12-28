package com.dessertpin.menu.photo;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** menu_photos 읽기·쓰기. 바이트는 내려줄 때만 읽는다. */
@Repository
@RequiredArgsConstructor
public class MenuPhotoStore {

	public record PhotoMeta(String contentType, String sha256, String credit, Instant uploadedAt) {
	}

	public record PhotoBytes(String contentType, byte[] bytes) {
	}

	private final JdbcTemplate jdbc;

	public Optional<PhotoMeta> findMeta(int menuId) {
		return jdbc.query("select content_type, sha256, credit, uploaded_at from menu_photos where menu_id = ?",
				(rs, i) -> new PhotoMeta(rs.getString("content_type"), rs.getString("sha256"), rs.getString("credit"),
						rs.getTimestamp("uploaded_at").toInstant()),
				menuId).stream().findFirst();
	}

	public Optional<PhotoBytes> findBytes(int menuId) {
		return jdbc.query("select content_type, bytes from menu_photos where menu_id = ?",
				(rs, i) -> new PhotoBytes(rs.getString("content_type"), rs.getBytes("bytes")),
				menuId).stream().findFirst();
	}

	/** 업로드는 사용 권한을 확인한 요청만 오므로 확인 시각과 올린 시각이 같다. */
	public void upsert(int menuId, String contentType, byte[] bytes, String sha256, String credit, Instant now) {
		Timestamp at = Timestamp.from(now);
		jdbc.update("""
			insert into menu_photos(menu_id, content_type, bytes, sha256, credit, rights_confirmed_at, uploaded_at)
			values (?, ?, ?, ?, ?, ?, ?)
			on conflict (menu_id) do update set content_type = excluded.content_type, bytes = excluded.bytes,
			  sha256 = excluded.sha256, credit = excluded.credit,
			  rights_confirmed_at = excluded.rights_confirmed_at, uploaded_at = excluded.uploaded_at
			""", menuId, contentType, bytes, sha256, credit, at, at);
	}

	public boolean delete(int menuId) {
		return jdbc.update("delete from menu_photos where menu_id = ?", menuId) > 0;
	}
}
