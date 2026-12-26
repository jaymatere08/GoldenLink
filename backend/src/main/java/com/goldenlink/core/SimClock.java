package com.goldenlink.core;

import org.springframework.stereotype.Component;

/** Simulation clock in seconds since scenario start. Speed is a real-time multiplier. */
@Component
public class SimClock {
    private double t = 0;
    private double speed = 1;
    private boolean paused = false;
    /** Scenario starts at 10:15 local time (Pune morning peak tail). */
    public static final int START_SECOND_OF_DAY = 10 * 3600 + 15 * 60;

    public synchronized double now() { return t; }
    public synchronized void advance(double simSeconds) { t += simSeconds; }
    public synchronized double speed() { return speed; }
    public synchronized void setSpeed(double s) { speed = Math.max(0.25, Math.min(120, s)); }
    public synchronized boolean paused() { return paused; }
    public synchronized void setPaused(boolean p) { paused = p; }

    public double hourOfDay() { return ((START_SECOND_OF_DAY + now()) / 3600.0) % 24.0; }

    public String clockLabel() {
        long s = (long) (START_SECOND_OF_DAY + now()) % 86400;
        return String.format("%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
    }
}
