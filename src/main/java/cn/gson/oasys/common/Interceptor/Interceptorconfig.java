package cn.gson.oasys.common.Interceptor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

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
                    "/oauth2/**",
                    "/api/auth/**",
                    "/captcha",
                    "/loginout",
                    "/static/**",
                    "/app/**",
                    "/sw.js",
                    "/api/health",
                    "/api/metrics/**",
                    "/api/open/**",
                    "/api/calendar/**",
                    "/manifest.webmanifest",
                    "/favicon.ico",
                    "/error",
                    "/",
                    "/index"
                );
    }
}
