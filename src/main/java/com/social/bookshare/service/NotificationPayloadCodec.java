package com.social.bookshare.service;

import com.social.bookshare.dto.NotificationMessage;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.stereotype.Component;

@Component
public class NotificationPayloadCodec {
    private final ObjectMapper mapper=new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    public String encode(NotificationMessage message) {
        try { return mapper.writeValueAsString(message); }
        catch(Exception error) { throw new IllegalArgumentException("Cannot encode notification",error); }
    }
    public NotificationMessage decode(String payload) {
        try { return mapper.readValue(payload,NotificationMessage.class); }
        catch(Exception error) { throw new IllegalArgumentException("Cannot decode notification",error); }
    }
}
