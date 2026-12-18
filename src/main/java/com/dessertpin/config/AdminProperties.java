package com.dessertpin.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("dessertpin.admin")
public record AdminProperties(@NotBlank String username, @NotBlank String passwordHash) {

	@Override
	public String toString() {
		return "AdminProperties[username=" + username + ", passwordHash=***]";
	}
}
