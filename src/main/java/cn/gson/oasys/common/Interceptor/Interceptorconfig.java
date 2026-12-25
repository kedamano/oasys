package cn.gson.oasys.common.Interceptor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

//配置拦截器
@Configuration
public class Interceptorconfig implements WebMvcConfigurer{

    @Autowired
    private recordInterceptor recordInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(recordInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns(
                    "/logins",
                    "/login/**",
                    "/captcha",
                    "/loginout",
                    "/static/**",
                    "/css/**",
                    "/js/**",
                    "/images/**",
                    "/fonts/**",
                    "/bootstrap/**",
                    "/easyui/**",
                    "/plugins/**",
                    "/image/**",
                    "/app/**",
                    "/error",
                    "/favicon.ico",
                    "/",
                    "/index"
                );
    }
}