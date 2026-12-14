package com.heima.avatar.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(AvatarPackProperties.class)
public class AvatarPackConfiguration {
}
