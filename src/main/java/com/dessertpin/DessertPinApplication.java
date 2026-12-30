package com.dessertpin;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan({"com.dessertpin.revalidate", "com.dessertpin.trend", "com.dessertpin.discovery",
		"com.dessertpin.recheck"})
public class DessertPinApplication {

	public static void main(String[] args) {
		SpringApplication.run(DessertPinApplication.class, args);
	}

}
