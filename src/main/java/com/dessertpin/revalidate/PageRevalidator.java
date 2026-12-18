package com.dessertpin.revalidate;

import java.util.List;

public interface PageRevalidator {

	// 구현은 예외를 던지지 않는다.
	void revalidate(List<String> paths);
}
