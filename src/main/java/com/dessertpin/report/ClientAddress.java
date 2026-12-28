package com.dessertpin.report;

import java.net.InetAddress;
import java.net.UnknownHostException;

/** 주소별 한도에 쓸 접속 주소를 정한다. */
final class ClientAddress {

	private ClientAddress() {
	}

	/** 원격 주소가 프록시(루프백·사설 대역)일 때만 X-Forwarded-For 첫 값을 믿는다. */
	static String resolve(String remoteAddress, String forwardedFor) {
		if (forwardedFor == null || !isProxy(remoteAddress)) {
			return remoteAddress;
		}
		int comma = forwardedFor.indexOf(',');
		String first = (comma < 0 ? forwardedFor : forwardedFor.substring(0, comma)).strip();
		// 메모리 키로 쓰므로 긴 값은 자른다. IP 주소 표기는 45자를 넘지 않는다.
		return first.isEmpty() ? remoteAddress : first.substring(0, Math.min(first.length(), 45));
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
