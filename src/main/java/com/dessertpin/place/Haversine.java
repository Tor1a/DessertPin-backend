package com.dessertpin.place;

public final class Haversine {

	private static final double EARTH_RADIUS_METERS = 6_371_000;

	private Haversine() {
	}

	/** 위도·경도(도)로 주어진 두 점의 대원 거리(m). */
	public static double meters(double lat1, double lng1, double lat2, double lng2) {
		double sinLat = Math.sin(Math.toRadians(lat2 - lat1) / 2);
		double sinLng = Math.sin(Math.toRadians(lng2 - lng1) / 2);
		double a = sinLat * sinLat
				+ Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * sinLng * sinLng;
		return 2 * EARTH_RADIUS_METERS * Math.asin(Math.sqrt(a));
	}
}
