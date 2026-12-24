package com.handcamera.ar.core;

/** Textures made by the platform. Any of them may be missing (null or not ready). */
public interface Pictures {
    Picture window(Win w);

    Picture keyboard();

    /** Sheet with the symbols of {@link IconSheet}. */
    Picture icons();

    Picture notice();

    Picture stats();

    /** One line of plain text, shown under the opening. */
    Picture caption(String text);

    /** Symbol and name of a web app, shown until its page appears. */
    Picture cover(Win w);
}
