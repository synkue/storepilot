package com.storepilot.seed;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

/**
 * 演示数据初始化入口：仅当传入 --storepilot.seed=true 时执行，完成后退出进程。
 * 用法：java -jar storepilot-api.jar --storepilot.seed=true --spring.main.web-application-type=none
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "storepilot.seed", havingValue = "true")
public class SeedRunner implements CommandLineRunner {

    private final SeedService seedService;
    private final ConfigurableApplicationContext context;

    @Override
    public void run(String... args) {
        int code = 0;
        try {
            seedService.seedAll();
        } catch (Exception e) {
            log.error("演示数据初始化失败: {}", e.getMessage(), e);
            code = 1;
        }
        final int exitCode = code;
        int exit = SpringApplication.exit(context, () -> exitCode);
        System.exit(exit);
    }
}
