package de.vantrex.skysens.client.features.visuals.fireveil.render;

/** An RGB colour with components from 0 to 1. */
record VeilTint(float r, float g, float b) {

    static VeilTint of(int rgb) {
        return new VeilTint((rgb >> 16 & 0xFF) / 255f, (rgb >> 8 & 0xFF) / 255f, (rgb & 0xFF) / 255f);
    }

    /** Mixed with white, 0 keeps the colour. */
    VeilTint lighter(float amount) {
        return new VeilTint(this.r + (1 - this.r) * amount, this.g + (1 - this.g) * amount, this.b + (1 - this.b) * amount);
    }

    /** The hue turned by some degrees around the grey axis. */
    VeilTint turned(float degrees) {
        final float cos = (float) Math.cos(Math.toRadians(degrees));
        final float side = (float) (Math.sin(Math.toRadians(degrees)) / Math.sqrt(3));
        final float base = (1 - cos) / 3;
        return new VeilTint(
                Math.clamp(this.r * (cos + base) + this.g * (base - side) + this.b * (base + side), 0f, 1f),
                Math.clamp(this.r * (base + side) + this.g * (cos + base) + this.b * (base - side), 0f, 1f),
                Math.clamp(this.r * (base - side) + this.g * (base + side) + this.b * (cos + base), 0f, 1f));
    }

}
