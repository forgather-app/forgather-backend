package com.forgather.domain.notification.model;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;

import com.forgather.domain.model.BaseTimeEntity;
import com.forgather.global.exception.BaseException;
import com.forgather.global.exception.BaseNullPointerException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 알림 종류별 제목·본문 템플릿. 종류당 한 행이며 V47 시드로 채운다.
 * 템플릿은 {변수} 자리표시자를 쓰고, 변수 이름은 종류가 선언한 것만 허용한다.
 * <p>
 * 템플릿 값은 서버 구성이므로 검증 실패는 서버 오류로 분류한다.
 * 삭제 경로가 없어 soft delete하지 않는다. 어드민 수정(상태 변경 메서드와 저장 시 검증)은 후속 이슈에서 추가한다.
 */
@Getter
@Entity
@Table(
    name = "notification_template",
    uniqueConstraints = @UniqueConstraint(name = NotificationTemplate.UK_TYPE, columnNames = "type")
)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationTemplate extends BaseTimeEntity {

    /**
     * type UNIQUE 제약 이름 (V47).
     */
    public static final String UK_TYPE = "UK_notification_template_type";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z][A-Za-z0-9]*)\\}");
    private static final int MAX_DESCRIPTION_LENGTH = 255;
    private static final int TITLE_TEMPLATE_COLUMN_LENGTH = 1000;
    private static final int BODY_TEMPLATE_COLUMN_LENGTH = 5000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 50)
    private NotificationType type;

    @Column(name = "description", nullable = false, length = MAX_DESCRIPTION_LENGTH)
    private String description;

    @Column(name = "title_template", nullable = false, length = TITLE_TEMPLATE_COLUMN_LENGTH)
    private String titleTemplate;

    @Column(name = "body_template", nullable = false, length = BODY_TEMPLATE_COLUMN_LENGTH)
    private String bodyTemplate;

    public NotificationTemplate(
        NotificationType type,
        String description,
        String titleTemplate,
        String bodyTemplate
    ) {
        validateType(type);
        validateDescription(type, description);
        validateTemplate(type, titleTemplate, "제목");
        validateTemplate(type, bodyTemplate, "본문");
        this.type = type;
        this.description = description;
        this.titleTemplate = titleTemplate;
        this.bodyTemplate = bodyTemplate;
    }

    private static void validateType(NotificationType type) {
        if (type == null) {
            throw new BaseNullPointerException("알림 템플릿의 종류는 null일 수 없습니다.");
        }
    }

    private static void validateDescription(NotificationType type, String description) {
        if (description == null) {
            throw new BaseNullPointerException("알림 템플릿 설명은 null일 수 없습니다. type: " + type);
        }
        if (description.isBlank()) {
            throw new BaseException("알림 템플릿 설명은 공백만 입력할 수 없습니다. type: " + type,
                HttpStatus.INTERNAL_SERVER_ERROR);
        }
        if (description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new BaseException("알림 템플릿 설명은 최대 %d자까지 가능합니다. type: %s, description.length: %d"
                .formatted(MAX_DESCRIPTION_LENGTH, type, description.length()), HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private static void validateTemplate(NotificationType type, String template, String field) {
        if (template == null) {
            throw new BaseNullPointerException("알림 %s 템플릿은 null일 수 없습니다. type: %s".formatted(field, type));
        }
        if (template.isBlank()) {
            throw new BaseException("알림 %s 템플릿은 공백만 입력할 수 없습니다. type: %s".formatted(field, type),
                HttpStatus.INTERNAL_SERVER_ERROR);
        }
        Set<String> undeclared = placeholdersOf(template);
        undeclared.removeAll(type.variables());
        if (!undeclared.isEmpty()) {
            throw new BaseException("알림 %s 템플릿에 선언되지 않은 변수가 있습니다. type: %s, variables: %s"
                .formatted(field, type, undeclared), HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private static Set<String> placeholdersOf(String template) {
        Set<String> names = new LinkedHashSet<>();
        Matcher matcher = PLACEHOLDER.matcher(template);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }

    /**
     * 변수 값으로 제목과 본문을 렌더링한다.
     * 변수 이름 집합은 종류가 선언한 집합과 정확히 같아야 하고 값은 null일 수 없다. 어긋나면 호출 코드의 버그이므로 서버 오류다.
     * 치환은 한 번만 지나가므로 값 안에 있는 {변수} 형태의 문자열은 치환하지 않고 그대로 둔다.
     */
    public NotificationContent render(Map<String, String> variables) {
        validateVariables(variables);
        return new NotificationContent(substitute(titleTemplate, variables), substitute(bodyTemplate, variables));
    }

    private void validateVariables(Map<String, String> variables) {
        if (variables == null) {
            throw new BaseNullPointerException("알림 템플릿 변수는 null일 수 없습니다. type: " + type);
        }
        if (!variables.keySet().equals(type.variables())) {
            throw new BaseException("알림 템플릿 변수가 선언과 다릅니다. type: %s, expected: %s, actual: %s"
                .formatted(type, type.variables(), variables.keySet()), HttpStatus.INTERNAL_SERVER_ERROR);
        }
        variables.forEach((name, value) -> {
            if (value == null) {
                throw new BaseException("알림 템플릿 변수 값은 null일 수 없습니다. type: %s, variable: %s"
                    .formatted(type, name), HttpStatus.INTERNAL_SERVER_ERROR);
            }
        });
    }

    /**
     * 시드는 SQL로 들어가 생성자 검증을 거치지 않으므로, 선언되지 않은 자리표시자를 여기서도 거른다.
     */
    private String substitute(String template, Map<String, String> variables) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder rendered = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(1);
            String value = variables.get(name);
            if (value == null) {
                throw new BaseException("알림 템플릿에 선언되지 않은 변수가 있습니다. type: %s, variable: %s"
                    .formatted(type, name), HttpStatus.INTERNAL_SERVER_ERROR);
            }
            matcher.appendReplacement(rendered, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(rendered);
        return rendered.toString();
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || !(o instanceof NotificationTemplate))
            return false;
        NotificationTemplate template = (NotificationTemplate)o;
        return id != null && Objects.equals(id, template.id);
    }

    @Override
    public int hashCode() {
        return NotificationTemplate.class.hashCode();
    }
}
