package com.heima; // 根包

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication; // 启动 Spring Boot
import org.springframework.boot.autoconfigure.SpringBootApplication; // 自动配置
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;

import java.net.InetAddress;
import java.net.UnknownHostException;

@Slf4j
@SpringBootApplication
public class AgentscopeDemoApplication {

    public static void main(String[] args) throws UnknownHostException {
        long startTime = System.currentTimeMillis();
        ConfigurableApplicationContext application = SpringApplication.run(AgentscopeDemoApplication.class, args);
        ConfigurableEnvironment environment = application.getEnvironment();
        String port = environment.getProperty("server.port");
        String ip = InetAddress.getLocalHost().getHostAddress();
        log.info("======================================");
        log.info("启动成功");
        log.info("""
               接口文档:\thttp://%s:%s/api
               """.formatted(ip, port));
        log.info("启动耗时: {} ms", System.currentTimeMillis() - startTime);
        log.info("======================================");
    }
}
