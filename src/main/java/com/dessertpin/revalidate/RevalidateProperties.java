package com.dessertpin.revalidate;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("dessertpin.revalidate")
public record RevalidateProperties(@NotBlank String nextOrigin, @NotBlank String secret) {

	@Override
	public String toString() {
		return "RevalidateProperties[nextOrigin=" + nextOrigin + ", secret=***]";
	}
}
