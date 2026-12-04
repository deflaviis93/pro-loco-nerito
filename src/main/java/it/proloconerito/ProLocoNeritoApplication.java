package it.proloconerito;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ProLocoNeritoApplication {

    public static void main(String[] args) {
        SpringApplication.run(ProLocoNeritoApplication.class, args);
    }
}
