package com.challenge;

import java.util.concurrent.atomic.AtomicLong;

public class Result {

    public String id;

    public AtomicLong totalImpressions = new AtomicLong();

    public AtomicLong totalClicks = new AtomicLong();

    public AtomicLong x100TotalSpend = new AtomicLong();

    public AtomicLong totalConversions = new AtomicLong();

    public Double cpa;

    public double ctr;

    public Double getCpa() {
        long conversions = totalConversions.get();
        if (conversions == 0) {
            return null;
        }
        cpa = (x100TotalSpend.get() / 100.0) / conversions;
        return cpa;
    }

    public double getCtr() {
        long impressions = totalImpressions.get();
        if (impressions == 0) {
            return 0.0;
        }
        ctr = (double) totalClicks.get() / impressions;
        return ctr;
    }
}
