package fr.trophyquest.webservice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.lambda.LambdaClient;

@Configuration
@Profile("prod & !local")
public class AwsConfig {
    @Bean
    public LambdaClient lambdaClient() {
        return LambdaClient.builder()
                .region(Region.EU_WEST_3)
                .build();
    }
}
