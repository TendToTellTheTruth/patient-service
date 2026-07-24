package com.patientservice.dentalagent;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ErrorTextTest {
    @Test
    public void fallsBackToExceptionTypeWhenMessageIsNull() {
        assertEquals("Exception", ErrorText.describe(new Exception()));
    }

    @Test
    public void preservesUsefulMessage() {
        assertEquals("连接失败", ErrorText.describe(new Exception("连接失败")));
    }
}
