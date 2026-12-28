package com.dessertpin.area;

public class AreaNotFoundException extends RuntimeException {

	public AreaNotFoundException(Integer id) {
		super("상권을 찾을 수 없습니다: " + id);
	}

	public AreaNotFoundException(String slug) {
		super("상권을 찾을 수 없습니다: " + slug);
	}
}
