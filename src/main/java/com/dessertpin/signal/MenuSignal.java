package com.dessertpin.signal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "menu_signals")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MenuSignal {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "menu_id", nullable = false)
	private Integer menuId;

	@Enumerated(EnumType.STRING)
	@Column(name = "signal_type", nullable = false)
	private SignalType signalType;

	@Column(name = "source_key")
	private String sourceKey;

	@Column(name = "evidence_url")
	private String evidenceUrl;

	private String note;

	@Column(name = "observed_at", nullable = false)
	private Instant observedAt;

	/** sourceKey는 이미 정리(앞뒤 공백 제거, 소문자)된 값이어야 한다. */
	public static MenuSignal of(Integer menuId, SignalType signalType, String sourceKey, String evidenceUrl,
			String note, Instant observedAt) {
		MenuSignal s = new MenuSignal();
		s.menuId = menuId;
		s.signalType = signalType;
		s.sourceKey = sourceKey;
		s.evidenceUrl = evidenceUrl;
		s.note = note;
		s.observedAt = observedAt;
		return s;
	}
}
