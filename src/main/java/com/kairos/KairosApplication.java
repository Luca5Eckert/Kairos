package com.kairos;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.Arrays;

@SpringBootApplication
@EnableAsync
@EnableScheduling
public class KairosApplication {

	public static void main(String[] args) {
		if (args.length > 0 && GraphRebuildApplication.NAME.equals(args[0])) {
			System.exit(GraphRebuildApplication.run(Arrays.copyOfRange(args, 1, args.length)));
		}
		SpringApplication.run(KairosApplication.class, args);
	}

}
