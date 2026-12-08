package ma.usms.campus360;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import ma.usms.campus360.controller.HealthController;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
class Campus360ApplicationTests {

	@Autowired
	private HealthController healthController;

	@Test
	void contextLoads() {
		assertEquals(HttpStatus.OK, healthController.health().getStatusCode());
	}

}
