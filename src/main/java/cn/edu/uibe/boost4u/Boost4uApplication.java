package cn.edu.uibe.boost4u;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("cn.edu.uibe.boost4u.mapper")
public class Boost4uApplication {
    public static void main(String[] args) {
        SpringApplication.run(Boost4uApplication.class, args);
    }
}
