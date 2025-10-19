package com.vehicle.communication;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * 车载通信工具主应用程序类
 */
@SpringBootApplication
@ComponentScan(basePackages = "com.vehicle.communication")
@EntityScan("com.vehicle.communication.entity")
@EnableJpaRepositories("com.vehicle.communication.config")
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }

}