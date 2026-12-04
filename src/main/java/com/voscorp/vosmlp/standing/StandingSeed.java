package com.voscorp.vosmlp.standing;

import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.auth.AppUserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@Order(10)
public class StandingSeed implements CommandLineRunner {
    private final StandingRecordRepository records;
    private final AppUserRepository users;

    public StandingSeed(StandingRecordRepository records, AppUserRepository users) {
        this.records = records;
        this.users = users;
    }

    @Override
    public void run(String... args) {
        if (records.count() > 0) { return; }
        AppUser student1 = users.findByUsername("student1").orElse(null);
        if (student1 == null) { return; }
        records.save(new StandingRecord(student1, StandingType.NOTE,
                "Опоздание на лекцию без предупреждения", "Асанов Бауыржан"));
        records.save(new StandingRecord(student1, StandingType.REMARK,
                "Нарушение правил внутреннего распорядка", "Администрация", LocalDateTime.now().minusMonths(1)));
    }
}