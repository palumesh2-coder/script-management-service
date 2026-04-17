package com.mastercard.mfn;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(scanBasePackages = "com.mastercard.mfn")
public class ScriptManagementServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(ScriptManagementServiceApplication.class, args);
	}

}
