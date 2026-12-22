package com.fixmap.config;

import java.io.IOException;
import java.util.Properties;
import java.util.Set;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.web.filter.CharacterEncodingFilter;
import org.springframework.web.servlet.support.AbstractAnnotationConfigDispatcherServletInitializer;

import jakarta.servlet.Filter;
import jakarta.servlet.MultipartConfigElement;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRegistration;
import jakarta.servlet.SessionTrackingMode;

/**
 * web.xml 대신 Spring을 등록하는 시작점. Tomcat이 시작할 때 자동으로 실행된다.
 * Spring Boot의 main() + 자동 설정이 하던 일을 여기와 설정 클래스들이 맡는다.
 */
public class WebAppInitializer extends AbstractAnnotationConfigDispatcherServletInitializer {

    /** 첨부 파일 1개 최대 크기 */
    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    /** 요청 1건 최대 크기 (파일 여러 개 포함) */
    private static final long MAX_REQUEST_SIZE = 55L * 1024 * 1024;

    /** 로그인 세션 쿠키 설정. 접속 주소가 https면 https에서만 쿠키를 보낸다. */
    @Override
    public void onStartup(ServletContext servletContext) throws ServletException {
        // 주소에 ;jsessionid=가 붙으면 링크를 공유할 때 로그인 세션이 새어 나가므로 쿠키만 쓴다.
        servletContext.setSessionTrackingModes(Set.of(SessionTrackingMode.COOKIE));
        servletContext.getSessionCookieConfig().setHttpOnly(true);
        servletContext.getSessionCookieConfig().setAttribute("SameSite", "Lax");
        try {
            Properties properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("db.properties"));
            servletContext.getSessionCookieConfig()
                    .setSecure(properties.getProperty("app.base-url", "").strip().startsWith("https://"));
        } catch (IOException e) {
            throw new ServletException("db.properties를 읽지 못했습니다", e);
        }
        super.onStartup(servletContext);
    }

    @Override
    protected Class<?>[] getRootConfigClasses() {
        return new Class<?>[] {RootConfig.class};
    }

    @Override
    protected Class<?>[] getServletConfigClasses() {
        return new Class<?>[] {WebConfig.class};
    }

    @Override
    protected String[] getServletMappings() {
        return new String[] {"/"};
    }

    /** 모든 요청·응답을 UTF-8로 처리 */
    @Override
    protected Filter[] getServletFilters() {
        return new Filter[] {new CharacterEncodingFilter("UTF-8", true)};
    }

    /** 파일 업로드(multipart) 허용 */
    @Override
    protected void customizeRegistration(ServletRegistration.Dynamic registration) {
        registration.setMultipartConfig(new MultipartConfigElement("", MAX_FILE_SIZE, MAX_REQUEST_SIZE, 0));
    }
}
