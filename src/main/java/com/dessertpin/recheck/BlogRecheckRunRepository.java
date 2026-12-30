package com.dessertpin.recheck;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class BlogRecheckRunRepository {

	/** 실행 한 번의 건수. */
	public record Counts(int attempted, int verified, int hidden, int revived, int searches) {
	}

	private static final RowMapper<BlogRecheckRun> MAPPER = (rs, i) -> new BlogRecheckRun(
			rs.getLong("id"),
			rs.getTimestamp("started_at").toInstant(),
			toInstant(rs.getTimestamp("finished_at")),
			rs.getInt("attempted"),
			rs.getInt("verified"),
			rs.getInt("hidden"),
			rs.getInt("revived"),
			rs.getInt("searches"),
			rs.getBoolean("quota_hit"),
			rs.getString("error"));

	private final JdbcTemplate jdbc;

	public long start(Instant now) {
		return jdbc.queryForObject("insert into blog_recheck_runs(started_at) values (?) returning id", Long.class,
				Timestamp.from(now));
	}

	/** 실행 중 건수를 저장한다. 끝났는지는 바꾸지 않는다. */
	public void saveProgress(long id, Counts c) {
		jdbc.update("""
			update blog_recheck_runs
			set attempted = ?, verified = ?, hidden = ?, revived = ?, searches = ?
			where id = ?
			""", c.attempted(), c.verified(), c.hidden(), c.revived(), c.searches(), id);
	}

	public void finish(long id, Counts c, Instant now, boolean quotaHit, String error) {
		jdbc.update("""
			update blog_recheck_runs
			set finished_at = ?, attempted = ?, verified = ?, hidden = ?, revived = ?, searches = ?,
			  quota_hit = ?, error = ?
			where id = ?
			""", Timestamp.from(now), c.attempted(), c.verified(), c.hidden(), c.revived(), c.searches(),
				quotaHit, error, id);
	}

	/** since 이후 시작한 실행들의 검색 호출 수 합. */
	public int searchesSince(Instant since) {
		return jdbc.queryForObject(
				"select coalesce(sum(searches), 0) from blog_recheck_runs where started_at >= ?", Integer.class,
				Timestamp.from(since));
	}

	public Optional<BlogRecheckRun> latest() {
		return jdbc.query("select * from blog_recheck_runs order by id desc limit 1", MAPPER).stream().findFirst();
	}

	Optional<BlogRecheckRun> find(long id) {
		return jdbc.query("select * from blog_recheck_runs where id = ?", MAPPER, id).stream().findFirst();
	}

	private static Instant toInstant(Timestamp ts) {
		return ts != null ? ts.toInstant() : null;
	}
}
