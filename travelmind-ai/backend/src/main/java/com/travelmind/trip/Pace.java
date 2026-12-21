package com.travelmind.trip;

public enum Pace {
    RELAXED(2), BALANCED(3), PACKED(4);

    private final int activitiesPerDay;

    Pace(int activitiesPerDay) {
        this.activitiesPerDay = activitiesPerDay;
    }

    public int activitiesPerDay() {
        return activitiesPerDay;
    }
}
