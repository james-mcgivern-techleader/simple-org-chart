package com.jm.simpleorgchart.history;
public final class HistoryNotFoundException extends RuntimeException {
    public HistoryNotFoundException(){super("History entry is unavailable");}
}
