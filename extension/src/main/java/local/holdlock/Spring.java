package local.holdlock;

/** A unit-mass spring like Compose's spring(dampingRatio, stiffness). */
final class Spring {
    private final float stiffness;
    private final float damping;
    float value;
    float target;
    private float velocity;

    Spring(float dampingRatio, float stiffness, float initial) {
        this.stiffness = stiffness;
        this.damping = 2f * dampingRatio * (float) Math.sqrt(stiffness);
        this.value = initial;
        this.target = initial;
    }

    void snap(float to) {
        value = to;
        target = to;
        velocity = 0;
    }

    /** @return Whether the spring is still moving. */
    boolean step(float seconds) {
        // Small fixed sub-steps keep the integration stable at any frame rate.
        int steps = Math.max(1, (int) Math.ceil(seconds / 0.002f));
        float dt = seconds / steps;
        for (int i = 0; i < steps; i++) {
            float force = -stiffness * (value - target) - damping * velocity;
            velocity += force * dt;
            value += velocity * dt;
        }
        if (Math.abs(value - target) < 0.001f && Math.abs(velocity) < 0.01f) {
            snap(target);
            return false;
        }
        return true;
    }
}
