package dev.frontline.client;

// Xaero 1.39.12 pans in block coordinates and scales in framebuffer pixels.
record MapProjection(double cameraX, double cameraZ, double scale,
                     int framebufferWidth, int framebufferHeight, int guiWidth, int guiHeight) {
    double screenX(double x) { return (framebufferWidth / 2 + (x - cameraX) * scale) * guiWidth / framebufferWidth; }
    double screenY(double z) { return (framebufferHeight / 2 + (z - cameraZ) * scale) * guiHeight / framebufferHeight; }
    int blockX(double x) { return block(x, framebufferWidth, guiWidth, cameraX); }
    int blockZ(double y) { return block(y, framebufferHeight, guiHeight, cameraZ); }

    private int block(double mouse, int framebuffer, int gui, double camera) {
        int pixel = (int) (mouse * framebuffer / gui);
        return (int) Math.floor(camera + (pixel - framebuffer / 2) / scale);
    }
}
