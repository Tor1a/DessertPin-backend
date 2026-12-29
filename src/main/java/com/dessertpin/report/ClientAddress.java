package com.dessertpin.report;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Collections;

/** 주소별 한도에 쓸 접속 주소를 정한다. */
final class ClientAddress {

	private ClientAddress() {
	}

	static String of(HttpServletRequest request) {
		// 헤더가 여러 줄이면 뒤에 덧붙인 줄까지 봐야 마지막 값을 알 수 있다.
		String forwardedFor = String.join(",", Collections.list(request.getHeaders("X-Forwarded-For")));
		return resolve(request.getRemoteAddr(), forwardedFor);
	}

	/**
	 * 원격 주소가 프록시(루프백·사설 대역)일 때만 X-Forwarded-For의 마지막 값을 쓴다. 앞쪽 값은 클라이언트가 마음대로 넣을 수 있다.
	 * 운영 환경의 앞단 프록시는 이 헤더에 실제 주소를 덧붙이거나 덮어써야 한다. Next rewrite는 클라이언트가 보낸 값을
	 * 그대로 넘기므로 그것만으로는 안 된다.
	 */
	static String resolve(String remoteAddress, String forwardedFor) {
		if (forwardedFor == null || !isProxy(remoteAddress)) {
			return remoteAddress;
		}
		String last = forwardedFor.substring(forwardedFor.lastIndexOf(',') + 1).strip();
		// 메모리 키로 쓰므로 긴 값은 자른다. IP 주소 표기는 45자를 넘지 않는다.
		return last.isEmpty() ? remoteAddress : last.substring(0, Math.min(last.length(), 45));
	}

	/** remoteAddress는 서블릿 컨테이너가 준 IP 표기라 이름 조회가 일어나지 않는다. */
	private static boolean isProxy(String remoteAddress) {
		try {
			InetAddress address = InetAddress.getByName(remoteAddress);
			byte[] bytes = address.getAddress();
			boolean uniqueLocal = bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
			return address.isLoopbackAddress() || address.isSiteLocalAddress() || uniqueLocal;
		}
		catch (UnknownHostException e) {
			return false;
		}
	}
}
