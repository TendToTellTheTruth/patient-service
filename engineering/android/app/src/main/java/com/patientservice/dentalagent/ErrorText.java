package com.patientservice.dentalagent;

public final class ErrorText {
    private ErrorText() {}

    public static String describe(Throwable error) {
        if (error == null) return "Unknown error";
        String message = error.getMessage();
        if (message != null && !message.isBlank()) return message;
        return error.getClass().getSimpleName();
    }
}
