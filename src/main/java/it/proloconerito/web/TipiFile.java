package it.proloconerito.web;

import org.springframework.boot.web.server.MimeMappings;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.server.servlet.ConfigurableServletWebServerFactory;
import org.springframework.stereotype.Component;

/** Tipi di file che Tomcat non conosce: il manifest della PWA va servito come application/manifest+json. */
@Component
public class TipiFile implements WebServerFactoryCustomizer<ConfigurableServletWebServerFactory> {

    @Override
    public void customize(ConfigurableServletWebServerFactory factory) {
        MimeMappings tipi = new MimeMappings(MimeMappings.DEFAULT);
        tipi.add("webmanifest", "application/manifest+json");
        factory.setMimeMappings(tipi);
    }
}
