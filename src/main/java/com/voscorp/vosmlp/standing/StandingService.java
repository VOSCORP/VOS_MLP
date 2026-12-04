package com.voscorp.vosmlp.standing;

import com.voscorp.vosmlp.audit.AuditAction;
import com.voscorp.vosmlp.audit.AuditService;
import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.auth.AppUserRepository;
import com.voscorp.vosmlp.auth.UserRole;
import com.voscorp.vosmlp.discipline.DisciplinaryNotice;
import com.voscorp.vosmlp.discipline.DisciplinaryNoticeRepository;
import com.voscorp.vosmlp.notifications.NotificationService;
import com.voscorp.vosmlp.students.Student;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.*;

@Service
public class StandingService {
    private static final Locale RU = Locale.forLanguageTag("ru");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private final StandingRecordRepository records;
    private final DisciplinaryNoticeRepository notices;
    private final AppUserRepository users;
    private final NotificationService notifications;
    private final AuditService audit;

    public StandingService(StandingRecordRepository records, DisciplinaryNoticeRepository notices,
                           AppUserRepository users, NotificationService notifications, AuditService audit) {
        this.records = records;
        this.notices = notices;
        this.users = users;
        this.notifications = notifications;
        this.audit = audit;
    }

    private static class Entry {
        final LocalDateTime when;
        final StandingType type;
        final String reason;
        final String source;

        Entry(LocalDateTime when, StandingType type, String reason, String source) {
            this.when = when;
            this.type = type;
            this.reason = reason;
            this.source = source;
        }
    }

    // Добавить запись в «Положение» человека
    public StandingRecord addRecord(AppUser subject, StandingType type, String reason, String source) {
        StandingRecord r = records.save(new StandingRecord(subject, type, reason, source));
        notifications.send(subject, "В вашем положении новая запись: " + type.getLabel()
                + " (минус " + type.getPoints() + " баллов). " + reason, "/standing");
        audit.system(AuditAction.STANDING_RECORD_ADDED, subject.getFullName() + " · " + type.getLabel(), reason);
        return r;
    }

    private String monthLabel(YearMonth ym) {
        return ym.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, RU) + " " + ym.getYear();
    }

    private String scoreClass(int score) {
        if (score >= 80) { return "ok"; }
        return score >= 50 ? "warn" : "bad";
    }

    // Данные страницы «Положение». Родитель видит положение своего ребёнка.
    public Map<String, Object> build(AppUser viewer) {
        String ownerName = viewer.getFullName();
        List<AppUser> owners = new ArrayList<>();
        Student student = null;

        if (viewer.getRole() == UserRole.PARENT) {
            student = viewer.getLinkedStudent();
            if (student != null) {
                ownerName = student.getFullName();
                for (AppUser u : users.findByLinkedStudent(student)) {
                    if (u.getRole() == UserRole.STUDENT || u.getRole() == UserRole.STAROSTA) { owners.add(u); }
                }
            }
        } else {
            owners.add(viewer);
            if (viewer.getRole() == UserRole.STUDENT || viewer.getRole() == UserRole.STAROSTA) {
                student = viewer.getLinkedStudent();
            }
        }

        List<Entry> entries = new ArrayList<>();
        for (AppUser o : owners) {
            for (StandingRecord r : records.findBySubjectOrderByCreatedAtDesc(o)) {
                entries.add(new Entry(r.getCreatedAt(), r.getType(), r.getReason(), r.getSource()));
            }
        }
        if (student != null) {
            for (DisciplinaryNotice n : notices.findByStudent(student)) {
                entries.add(new Entry(n.getCreatedAt(), StandingType.DISCIPLINARY, n.getReason(), "Администрация"));
            }
        }
        entries.sort((a, b) -> b.when.compareTo(a.when));

        // баллы по месяцам: в каждом месяце счёт начинается со 100
        YearMonth now = YearMonth.now();
        Map<YearMonth, Integer> deducted = new HashMap<>();
        for (Entry e : entries) {
            deducted.merge(YearMonth.from(e.when), e.type.getPoints(), Integer::sum);
        }
        List<Map<String, Object>> history = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            YearMonth ym = now.minusMonths(i);
            int score = Math.max(0, 100 - deducted.getOrDefault(ym, 0));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("label", monthLabel(ym));
            m.put("score", score);
            m.put("scoreClass", scoreClass(score));
            history.add(m);
        }

        List<Map<String, Object>> entryViews = new ArrayList<>();
        for (Entry e : entries) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("dateText", e.when.format(DATE_TIME));
            m.put("typeLabel", e.type.getLabel());
            m.put("typeClass", e.type.getCss());
            m.put("points", "−" + e.type.getPoints());
            m.put("reason", e.reason);
            m.put("source", e.source);
            m.put("monthLabel", monthLabel(YearMonth.from(e.when)));
            m.put("current", YearMonth.from(e.when).equals(now));
            entryViews.add(m);
        }

        int current = Math.max(0, 100 - deducted.getOrDefault(now, 0));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ownerName", ownerName);
        result.put("monthLabel", monthLabel(now));
        result.put("score", current);
        result.put("scoreClass", scoreClass(current));
        result.put("deducted", deducted.getOrDefault(now, 0));
        result.put("history", history);
        result.put("entries", entryViews);
        return result;
    }
}