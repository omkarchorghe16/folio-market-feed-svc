package com.stocknews.mutualfund.nav;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** mfapi.in, a free service without a key that serves AMFI's daily NAVs of every mutual fund plan since its launch. */
@Component
@ConfigurationProperties(prefix = "mfapi")
@Data
public class MfApiProperties {
    private String baseUrl = "https://api.mfapi.in";
    private int timeoutSeconds = 15;
}
