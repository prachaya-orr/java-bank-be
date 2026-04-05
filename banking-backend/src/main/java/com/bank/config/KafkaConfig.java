package com.bank.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

@Configuration
@ConditionalOnBean(KafkaAdmin.class)
public class KafkaConfig {

    @Bean
    public NewTopic transactionEventsTopic() {
        return TopicBuilder.name("transaction-events").partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic auditLogTopic() {
        return TopicBuilder.name("audit-log").partitions(3).replicas(1).build();
    }
}
