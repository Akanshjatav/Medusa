package com.medusa.application;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * The only executable composition root. Sibling packages are not scanned by default, so core and
 * installed modules are listed here explicitly; core itself never scans for modules.
 */
@SpringBootApplication(
        scanBasePackages = {"com.medusa.application", "com.medusa.core", "com.medusa.modules"})
@ConfigurationPropertiesScan({"com.medusa.application", "com.medusa.core", "com.medusa.modules"})
public class MedusaApplication {

    public static void main(String[] args) {
        // Every instance runs in UTC, whatever the host's zone. The PostgreSQL driver also sends this
        // zone when it connects, and the server rejects legacy names such as Asia/Calcutta.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SpringApplication.run(MedusaApplication.class, args);
    }
}
