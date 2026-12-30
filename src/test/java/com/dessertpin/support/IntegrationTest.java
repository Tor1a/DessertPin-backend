package com.dessertpin.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

// 모든 테스트가 같은 컨텍스트를 공유하도록 관리자 계정(admin / test-password)과 MockMvc 설정을 여기에 둔다.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"dessertpin.admin.username=admin",
		"dessertpin.admin.password-hash=$2a$10$YoYWZ1cbO.zarSs2mnH9YeDfDzKBI9FApEpqeXewLG92d02odrcF6",
		"dessertpin.revalidate.secret=test-revalidate-secret",
		"dessertpin.trend.schedule-enabled=false",
		"dessertpin.trend.pause-millis=0",
		"dessertpin.discovery.schedule-enabled=false",
		"dessertpin.blog-recheck.schedule-enabled=false",
		"dessertpin.blog-recheck.delay-ms=0"
})
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, RevalidatorTestConfiguration.class,
		ClockTestConfiguration.class, SearchTrendTestConfiguration.class,
		DiscoveryTestConfiguration.class })
public abstract class IntegrationTest {
}
