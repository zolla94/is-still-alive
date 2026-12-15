package com.example.checkinbot;

public record CheckState(long lastCheckEpochSec, boolean alertSent) {
}
