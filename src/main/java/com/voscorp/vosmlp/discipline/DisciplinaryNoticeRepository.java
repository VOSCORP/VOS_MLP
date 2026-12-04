package com.voscorp.vosmlp.discipline;

import com.voscorp.vosmlp.students.Student;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DisciplinaryNoticeRepository extends JpaRepository<DisciplinaryNotice, Long> {
    long countByStudent(Student student);
    boolean existsByApplicationId(Long applicationId);
    List<DisciplinaryNotice> findByStudent(Student student);
}