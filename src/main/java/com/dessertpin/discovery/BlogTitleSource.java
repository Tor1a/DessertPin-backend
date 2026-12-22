package com.dessertpin.discovery;

import java.util.List;

public interface BlogTitleSource {

	boolean available();

	/** page는 1부터, 한 쪽 100건. 실패는 TrendSourceException. */
	List<BlogPost> fetch(String query, int page);
}
