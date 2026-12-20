package com.glowandwick;

import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(
        exclude = org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration.class)
public class Store {
    public static void main(String[] args) {
        SpringApplication.run(Store.class, args);
    }
}
