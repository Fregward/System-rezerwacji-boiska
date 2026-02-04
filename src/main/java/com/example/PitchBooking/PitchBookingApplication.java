package com.example.PitchBooking;



import io.camunda.zeebe.spring.client.annotation.Deployment;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@Deployment(resources = { "classpath*:/model/*.bpmn", "classpath*:/forms/*.form" })
public class PitchBookingApplication {

	public static void main(String[] args) {
		SpringApplication.run(PitchBookingApplication.class, args);
	}

}
