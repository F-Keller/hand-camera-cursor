package com.handcamera.ar.core;

/**
 * The slice of OpenGL ES the renderer uses. Behind an interface so the very same drawing code runs
 * in the headset and in the tests on a PC. Colours are premultiplied everywhere.
 */
public interface Gpu {
    /** Compiles and links; throws IllegalStateException with the driver's message on failure. */
    int program(String vertex, String fragment);

    int uniform(int program, String name);

    void use(int program);

    void set(int location, float a);

    void set(int location, float a, float b);

    void set(int location, float a, float b, float c);

    void set(int location, float a, float b, float c, float d);

    void set2(int location, float[] values, int count);

    void set4(int location, float[] values, int count);

    /** Matrices are column-major, as OpenGL stores them. */
    void setMatrix2(int location, float[] m);

    void setMatrix3(int location, float[] m);

    void setMatrix4(int location, float[] m);

    void texture(int location, int unit, int texture, boolean external);

    /** Draws the square from -1 to 1 through attribute {@code aPos}. */
    void quad();

    /** Creates a texture with a framebuffer around it: {framebuffer, texture}. */
    int[] target(int width, int height);

    void deleteTarget(int[] target);

    /** Draws go to this framebuffer from now on; 0 is the screen. */
    void into(int framebuffer, int width, int height);

    void viewport(int x, int y, int width, int height);

    void clear(float r, float g, float b, float a);

    void blend(boolean on);
}
