package com.dessertpin;

import org.springframework.boot.SpringApplication;

public class TestDessertPinApplication {

	public static void main(String[] args) {
		SpringApplication.from(DessertPinApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
