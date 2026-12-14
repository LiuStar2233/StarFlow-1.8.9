package io.starflow.module.audio.engine;

/**
 * Internal controller to manage volume fading for an AudioSource.
 * This should be managed and updated by the SoundEngine on the audio thread.
 */
public class GainController {
    private final AudioSource source;
    private float currentGain;
    private float targetGain;
    private float step;
    private boolean done = false;

    public GainController(AudioSource source, float initialGain) {
        this.source = source;
        this.currentGain = initialGain;
        this.targetGain = initialGain;
        this.source.setVolume(initialGain);
    }

    public void setTarget(float target, int ticks) {
        this.targetGain = Math.max(0.0f, Math.min(1.0f, target));
        if (ticks <= 0 || this.targetGain == this.currentGain) {
            this.currentGain = targetGain;
            this.done = true;
        } else {
            this.step = Math.abs(targetGain - currentGain) / ticks;
            this.done = false;
        }
    }

    /**
     * Updates the gain and returns true if the target gain has been reached.
     * @return true if done, false otherwise.
     */
    public boolean update() {
        if (done) {
            return true;
        }

        if (Math.abs(currentGain - targetGain) < 0.0001f) {
            currentGain = targetGain;
            done = true;
        } else if (currentGain < targetGain) {
            currentGain = Math.min(currentGain + step, targetGain);
        } else {
            currentGain = Math.max(currentGain - step, targetGain);
        }

        source.setVolume(currentGain);
        return done;
    }
}