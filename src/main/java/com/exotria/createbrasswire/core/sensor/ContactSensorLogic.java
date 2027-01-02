package com.exotria.createbrasswire.core.sensor;

import com.exotria.createbrasswire.core.value.TargetRef;

/**
 * Pure-Java contact and {@code HoldTicks} visitor-latch state machine shared by the
 * Redstone-silent {@code Brass Pressure Plate} and {@code Brass Tripwire Hook}.
 *
 * <p>Holds visitor telemetry ({@code Occupant}, {@code LastName}, {@code IsPlayer},
 * {@code IsHostile}, {@code TripDistance}) for a configurable {@code HoldTicks} window
 * (default {@code 100} ticks / {@code 5s}) after a sprinting player or fast cart crosses,
 * then sleeps completely at {@code 0} ticks until the next physical contact.
 */
public final class ContactSensorLogic {

    public static final int DEFAULT_HOLD_TICKS = 100;
    public static final int MIN_HOLD_TICKS = 0;
    public static final int MAX_HOLD_TICKS = 1200;
    public static final int MAX_TRIPWIRE_SPAN = 24;

    private ContactSensorLogic() {}

    public static int clampHoldTicks(double raw) {
        if (!Double.isFinite(raw)) {
            return DEFAULT_HOLD_TICKS;
        }
        return Math.max(MIN_HOLD_TICKS, Math.min(MAX_HOLD_TICKS, (int) Math.rint(raw)));
    }

    public record ContactSample(
            TargetRef occupant,
            String lastName,
            boolean isPlayer,
            boolean isHostile,
            int entityCount,
            int totalItemCount,
            double tripDistance
    ) {}

    /** Mutable latch state owned by a pressure plate or tripwire hook block entity. */
    public static final class LatchState {
        private boolean physicallyOccupied = false;
        private int holdRemaining = 0;
        private int liveCount = 0;
        private int totalItemCount = 0;
        private TargetRef occupant = TargetRef.EMPTY;
        private String lastName = "";
        private boolean isPlayer = false;
        private boolean isHostile = false;
        private double tripDistance = 0.0;

        /** Records live physical contact and refreshes the visitor latch window. */
        public void recordContact(ContactSample sample, int holdTicks) {
            if (sample == null) {
                return;
            }
            physicallyOccupied = true;
            holdRemaining = clampHoldTicks(holdTicks);
            liveCount = Math.max(1, sample.entityCount());
            totalItemCount = Math.max(0, sample.totalItemCount());
            occupant = sample.occupant() == null ? TargetRef.EMPTY : sample.occupant();
            lastName = sample.lastName() == null ? "" : sample.lastName();
            isPlayer = sample.isPlayer();
            isHostile = sample.isHostile();
            tripDistance = Math.max(0.0, sample.tripDistance());
        }

        /**
         * Advances the latch timer by {@code deltaTicks} when no entity is currently touching the
         * sensor. Returns {@code true} if the latch just expired (caller should refresh wire outputs).
         */
        public boolean tickWhenVacant(int deltaTicks) {
            boolean wasActive = isOutputActive();
            physicallyOccupied = false;
            liveCount = 0;
            if (holdRemaining > 0) {
                holdRemaining = Math.max(0, holdRemaining - Math.max(1, deltaTicks));
            }
            if (holdRemaining == 0) {
                clearVisitorFields();
                return wasActive;
            }
            return false;
        }

        /** Immediately clears any held visitor latch (triggered by {@code ClearLatch} input). */
        public boolean clearLatch() {
            boolean hadData = isOutputActive() || !lastName.isEmpty() || occupant.isValid();
            physicallyOccupied = false;
            holdRemaining = 0;
            liveCount = 0;
            clearVisitorFields();
            return hadData;
        }

        private void clearVisitorFields() {
            totalItemCount = 0;
            occupant = TargetRef.EMPTY;
            lastName = "";
            isPlayer = false;
            isHostile = false;
            tripDistance = 0.0;
        }

        public boolean isPhysicallyOccupied() { return physicallyOccupied; }
        public boolean isOutputActive() { return physicallyOccupied || holdRemaining > 0; }
        public int holdRemaining() { return holdRemaining; }
        public int liveCount() { return liveCount; }
        public int totalItemCount() { return totalItemCount; }
        public TargetRef occupant() { return occupant; }
        public String lastName() { return lastName; }
        public boolean isPlayer() { return isPlayer; }
        public boolean isHostile() { return isHostile; }
        public double tripDistance() { return tripDistance; }

        public void restore(
                boolean occupied,
                int holdRemaining,
                int liveCount,
                int totalItemCount,
                TargetRef occupant,
                String lastName,
                boolean isPlayer,
                boolean isHostile,
                double tripDistance
        ) {
            this.physicallyOccupied = occupied;
            this.holdRemaining = Math.max(0, Math.min(MAX_HOLD_TICKS, holdRemaining));
            this.liveCount = Math.max(0, liveCount);
            this.totalItemCount = Math.max(0, totalItemCount);
            this.occupant = occupant == null ? TargetRef.EMPTY : occupant;
            this.lastName = lastName == null ? "" : lastName;
            this.isPlayer = isPlayer;
            this.isHostile = isHostile;
            this.tripDistance = Math.max(0.0, tripDistance);
        }
    }
}
