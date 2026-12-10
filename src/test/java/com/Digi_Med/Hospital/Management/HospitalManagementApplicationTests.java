package com.Digi_Med.Hospital.Management;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Boots the whole app on H2: Flyway builds every table and Hibernate validates every entity against it. */
@SpringBootTest
@ActiveProfiles("test")
class HospitalManagementApplicationTests {

	@Test
	void contextLoads() {
	}

}
