package com.voscorp.vosmlp.messages;

import com.voscorp.vosmlp.audit.AuditAction;
import com.voscorp.vosmlp.audit.AuditService;
import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.auth.AppUserRepository;
import com.voscorp.vosmlp.auth.UserRole;
import com.voscorp.vosmlp.notifications.NotificationService;
import com.voscorp.vosmlp.standing.StandingService;
import com.voscorp.vosmlp.standing.StandingType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

// Если преподаватель не ответил на важное письмо в срок: письмо уходит админам,
// а преподавателю автоматически ставится замечание за халатность.
@Service
public class LetterEscalationService {
    private final LetterThreadRepository threads;
    private final LetterRepository letters;
    private final AppUserRepository users;
    private final LetterService letterService;
    private final StandingService standing;
    private final NotificationService notifications;
    private final AuditService audit;
    private final long deadlineMinutes;
    private final int importantPriority;

    public LetterEscalationService(LetterThreadRepository threads, LetterRepository letters, AppUserRepository users,
                                   LetterService letterService, StandingService standing,
                                   NotificationService notifications, AuditService audit,
                                   @Value("${vos.messages.reply-deadline-minutes:2160}") long deadlineMinutes,
                                   @Value("${vos.messages.important-priority:8}") int importantPriority) {
        this.threads = threads;
        this.letters = letters;
        this.users = users;
        this.letterService = letterService;
        this.standing = standing;
        this.notifications = notifications;
        this.audit = audit;
        this.deadlineMinutes = deadlineMinutes;
        this.importantPriority = importantPriority;
    }

    // проверка раз в минуту
    @Scheduled(initialDelay = 30_000, fixedDelay = 60_000)
    public void checkOverdue() {
        LocalDateTime limit = LocalDateTime.now().minusMinutes(deadlineMinutes);
        for (LetterThread t : threads.findByRequiresReplyTrueAndAnsweredFalseAndEscalatedFalse()) {
            if (t.getInitiator() == null) { continue; }
            if (t.getRecipient().getRole() != UserRole.TEACHER) { continue; }
            if (t.getPriority() < importantPriority) { continue; }
            if (!t.getCreatedAt().isBefore(limit)) { continue; }
            escalate(t);
        }
    }

    private String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }

    private String deadlineText() {
        return deadlineMinutes % 60 == 0 ? (deadlineMinutes / 60) + " ч" : deadlineMinutes + " мин";
    }

    private void escalate(LetterThread t) {
        AppUser teacher = t.getRecipient();
        t.markEscalated();
        threads.save(t);

        String firstBody = letters.findByThreadOrderByCreatedAtAsc(t).stream()
                .findFirst().map(Letter::getBody).orElse("");
        String body = "Преподаватель " + teacher.getFullName() + " не ответил на письмо в течение "
                + deadlineText() + ".\nОтправитель: " + t.getInitiator().getFullName()
                + "\nТема: " + t.getSubject() + "\n\nТекст письма:\n" + cut(firstBody, 1500);
        for (AppUser admin : users.findByRole(UserRole.ADMIN)) {
            letterService.sendFromSystem(admin, cut("Не отвечено в срок: " + t.getSubject(), 190), body,
                    t.getCategory(), t.getPriority());
        }

        standing.addRecord(teacher, StandingType.REMARK,
                cut("Не ответил на письмо «" + t.getSubject() + "» в течение " + deadlineText() + " (халатность)", 480),
                "Система");
        notifications.send(t.getInitiator(),
                "Преподаватель не ответил в срок: ваш запрос передан администрации.", "/messages/" + t.getId());
        audit.system(AuditAction.LETTER_ESCALATED, "Письмо «" + t.getSubject() + "» для " + teacher.getFullName(),
                "Нет ответа более " + deadlineText() + ", передано администрации, преподавателю выставлено замечание");
    }
}