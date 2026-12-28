package com.dessertpin.menu.chain;

public class ChainNoteNotFoundException extends RuntimeException {

	public ChainNoteNotFoundException(long id) {
		super("체인 판매 정보를 찾을 수 없습니다: " + id);
	}
}
