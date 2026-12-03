package com.jm.simpleorgchart.history.compare;

/** Fixed public codes only; never copy a persistence/parser exception into the response. */
public final class HistoryComparisonException extends IllegalStateException {
    public enum Code { HISTORY_BEFORE_BASELINE, HISTORY_INTEGRITY_ERROR, HISTORY_COMPARISON_LIMIT }
    private final Code code;
    public HistoryComparisonException(Code code) { super(code.name()); this.code=code; }
    public Code code() { return code; }
}
