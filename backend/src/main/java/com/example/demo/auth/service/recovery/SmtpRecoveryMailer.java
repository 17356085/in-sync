package com.example.demo.auth.service.recovery;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
class SmtpRecoveryMailer {
    private final JavaMailSender sender;
    private final String from;
    private final boolean configured;

    SmtpRecoveryMailer(ObjectProvider<JavaMailSender> senders,
            @Value("${app.auth.recovery.mail-from:}") String from,
            @Value("${spring.mail.host:}") String host) {
        this.sender = senders.getIfAvailable();
        this.from = from.trim();
        this.configured = sender != null && !this.from.isBlank() && !host.isBlank();
    }

    boolean isConfigured() {
        return configured;
    }

    void sendCode(String email, String code, boolean passwordReset) {
        send(email, code, passwordReset ? "重置密码" : "验证恢复邮箱");
    }

    void sendContactChangeCode(String email, String code) {
        send(email, code, "绑定新邮箱");
    }

    void sendContactIdentityCode(String email, String code, String target) {
        send(email, code, "验证更换" + ("phone".equals(target) ? "手机号" : "邮箱"));
    }

    void sendExportCode(String email, String code) {
        send(email, code, "导出个人数据");
    }

    void sendClosureCode(String email, String code) {
        send(email, code, "注销账号");
    }

    private void send(String email, String code, String action) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("同频 · " + action + "验证码");
        message.setText("你的" + action + "验证码为 " + code + "，10 分钟内有效。\n"
                + "请在同频页面输入验证码。请勿把验证码告诉他人。\n"
                + "如果你没有发起此请求，可以忽略这封邮件。");
        sender.send(message);
    }
}
