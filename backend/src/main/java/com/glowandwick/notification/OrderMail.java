package com.glowandwick.notification;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderMail {
    private final JdbcTemplate db;
    private final JavaMailSender mail;

    @Value("${MAIL_FROM:store@localhost}")
    String sender;

    public OrderMail(JdbcTemplate db, JavaMailSender mail) {
        this.db = db;
        this.mail = mail;
    }

    @Scheduled(fixedDelay = 5000)
    @Transactional
    public void dispatch() {
        for (var n : db.queryForList(
                "select * from notifications where sent_at is null and next_attempt<=now() order by id limit 5 for update skip locked")) {
            try {
                var m = new SimpleMailMessage();
                m.setFrom(sender);
                m.setTo((String) n.get("email"));
                var template = db.queryForMap("select email_subject,email_body from studio_settings where id=1");
                m.setSubject((String) template.get("email_subject"));
                m.setText(((String) template.get("email_body"))
                        .replace("{order}", n.get("order_id").toString())
                        .replace("{status}", n.get("status").toString()));
                mail.send(m);
                db.update("update notifications set sent_at=now() where id=?", n.get("id"));
            } catch (MailException e) {
                db.update(
                        "update notifications set attempts=attempts+1,next_attempt=now()+interval '1 minute'*least(60,attempts+1) where id=?",
                        n.get("id"));
            }
        }
    }
}
