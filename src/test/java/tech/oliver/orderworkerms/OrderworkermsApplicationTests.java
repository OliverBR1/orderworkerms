package tech.oliver.orderworkerms;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@Import(ServiceConnectionConfig.class)
@SpringBootTest
class OrderworkermsApplicationTests extends ContainersConfig {

	@Test
	void contextLoads() {
	}

}
