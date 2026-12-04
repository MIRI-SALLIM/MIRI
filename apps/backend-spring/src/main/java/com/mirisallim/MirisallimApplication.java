package com.mirisallim;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

// No chain authenticates with a username and password, and the default in-memory user would log a
// generated password at startup.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class MirisallimApplication {

  public static void main(String[] args) {
    SpringApplication.run(MirisallimApplication.class, args);
  }
}
