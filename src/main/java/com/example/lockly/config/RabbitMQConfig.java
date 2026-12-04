package com.example.lockly.config;

import com.example.lockly.exception.retryException.RetryableAppException;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.amqp.RabbitRetryTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.retry.policy.SimpleRetryPolicy;

import java.util.Map;

@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE = "post.exchange";

    // Create post
    public static final String POST_NOTIFICATION_QUEUE = "post.notification.queue";
    public static final String POST_KEY = "post.create";

    // Detect nfws
    public static final String IMAGE_NSFW_QUEUE = "image.detect.nfws.queue";
    public static final String IMAGE_DETECT_KEY = "image.detect.nfws";

    // Dead letters: messages rejected or out of retries
    public static final String DEAD_LETTER_EXCHANGE = "post.dlx";
    public static final String POST_NOTIFICATION_DLQ = POST_NOTIFICATION_QUEUE + ".dlq";
    public static final String IMAGE_NSFW_DLQ = IMAGE_NSFW_QUEUE + ".dlq";

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(
            ConnectionFactory connectionFactory,
            MessageConverter messageConverter) {

        RabbitTemplate rabbitTemplate = new RabbitTemplate(connectionFactory);
        rabbitTemplate.setMessageConverter(messageConverter);

        return rabbitTemplate;
    }

    // Retry only retryable errors; others go straight to the dead letter queue.
    @Bean
    public RabbitRetryTemplateCustomizer listenerRetryPolicy(
            @Value("${spring.rabbitmq.listener.simple.retry.max-attempts:3}") int maxAttempts) {

        return (target, retryTemplate) -> {
            if (target == RabbitRetryTemplateCustomizer.Target.LISTENER) {
                retryTemplate.setRetryPolicy(new SimpleRetryPolicy(
                        maxAttempts,
                        Map.of(
                                RetryableAppException.class, true,
                                AmqpRejectAndDontRequeueException.class, false
                        ),
                        true,
                        true
                ));
            }
        };
    }

    // Queue
    @Bean
    public Queue queueNotificationFcm() {
        return QueueBuilder.durable(POST_NOTIFICATION_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(POST_NOTIFICATION_DLQ)
                .build();
    }

    @Bean
    public Queue queueDetectNfws() {
        return QueueBuilder.durable(IMAGE_NSFW_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(IMAGE_NSFW_DLQ)
                .build();
    }

    @Bean
    public Queue notificationDeadLetterQueue() {
        return QueueBuilder.durable(POST_NOTIFICATION_DLQ).build();
    }

    @Bean
    public Queue nsfwDeadLetterQueue() {
        return QueueBuilder.durable(IMAGE_NSFW_DLQ).build();
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE);
    }

    @Bean
    public Binding bindingNotificationDlq(Queue notificationDeadLetterQueue, DirectExchange deadLetterExchange) {
        return BindingBuilder
                .bind(notificationDeadLetterQueue)
                .to(deadLetterExchange)
                .with(POST_NOTIFICATION_DLQ);
    }

    @Bean
    public Binding bindingNsfwDlq(Queue nsfwDeadLetterQueue, DirectExchange deadLetterExchange) {
        return BindingBuilder
                .bind(nsfwDeadLetterQueue)
                .to(deadLetterExchange)
                .with(IMAGE_NSFW_DLQ);
    }

    // Exchange
    @Bean
    public DirectExchange exchange() {
        return new DirectExchange(EXCHANGE);
    }

    // Binding (queue <-> exchange)
    @Bean
    public Binding bindingNotificationFcm(Queue queueNotificationFcm, DirectExchange exchange) {
        return BindingBuilder
                .bind(queueNotificationFcm)
                .to(exchange)
                .with(POST_KEY);
    }

    @Bean
    public Binding bindingDetectNfws(Queue queueDetectNfws, DirectExchange exchange) {
        return BindingBuilder
                .bind(queueDetectNfws)
                .to(exchange)
                .with(IMAGE_DETECT_KEY);
    }
}
