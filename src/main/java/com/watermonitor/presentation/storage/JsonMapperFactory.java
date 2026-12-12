package com.watermonitor.presentation.storage;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;

import java.time.LocalDateTime;

/**
 * 持久化专用 {@link ObjectMapper} 工厂。
 *
 * <h2>为什么不能直接 new ObjectMapper()</h2>
 * <p>Jackson 默认把 {@code LocalDateTime} 写成数组（如 {@code [2026,11,28,14,9,32]}），
 * 与报文/文件约定的 {@code yyyy-MM-dd HH:mm:ss} 不一致。这里注册
 * {@link JavaTimeModule} 并指定自定义序列化/反序列化器，保证读写格式统一。</p>
 *
 * <h2>配置</h2>
 * <ul>
 *     <li>忽略未知字段：旧版本文件多了字段也能读；</li>
 *     <li>不把时间写成时间戳；</li>
 *     <li>枚举按名称读写（RIVER、GENERAL），不要改成数字。</li>
 * </ul>
 */
public final class JsonMapperFactory {

    private JsonMapperFactory() {
    }

    /** 创建一个线程安全的 ObjectMapper；可在多个 PersistenceServiceImpl 间共享。 */
    public static ObjectMapper create() {
        JavaTimeModule timeModule = new JavaTimeModule();
        timeModule.addSerializer(LocalDateTime.class,
                new LocalDateTimeSerializer(StorageLayout.DATE_TIME_FORMATTER));
        timeModule.addDeserializer(LocalDateTime.class,
                new LocalDateTimeDeserializer(StorageLayout.DATE_TIME_FORMATTER));

        return new ObjectMapper()
                .registerModule(timeModule)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }
}
