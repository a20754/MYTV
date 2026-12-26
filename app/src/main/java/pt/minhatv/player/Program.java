package pt.minhatv.player;

/** Um programa do guia. Horas em segundos desde 1970. */
public final class Program {
    public final String title, description;
    public final long start, stop;

    public Program(String title, String description, long start, long stop) {
        this.title = title;
        this.description = description;
        this.start = start;
        this.stop = stop;
    }
}
