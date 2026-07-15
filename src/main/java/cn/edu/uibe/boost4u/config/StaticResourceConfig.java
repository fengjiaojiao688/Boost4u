package cn.edu.uibe.boost4u.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class StaticResourceConfig implements WebMvcConfigurer {
    /**
     * The original frontend references /static/app.js and /static/images/*.
     * Spring Boot's default classpath mapping exposes those files at the root,
     * so keep the original URL contract as an additional resource alias.
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/static/**")
                .addResourceLocations("classpath:/static/");
    }
}
