package com.voscorp.vosmlp.common;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// Включает фоновые проверки (например, срок ответа на письма)
@Configuration
@EnableScheduling
public class SchedulingConfig {}