package com.jm.simpleorgchart.history;
/** Fixed public conflict category; underlying state and persistence details stay private. */
public class HistoryControlConflictException extends RuntimeException {
    public HistoryControlConflictException(){super("History control is stale or unsafe");}
}
