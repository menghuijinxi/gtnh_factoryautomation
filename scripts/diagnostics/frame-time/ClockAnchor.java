import java.time.Instant;
/** Correlate QPC-based nanoTime with UTC; retain the narrowest bracket. */
public class ClockAnchor {
    public static void main(String[] args) {
        long best = Long.MAX_VALUE, chosen = 0, epoch = 0;
        for (int i = 0; i < 100; i++) {
            long a = System.nanoTime(); Instant t = Instant.now(); long b = System.nanoTime();
            if (b-a < best) { best=b-a; chosen=a+(b-a)/2; epoch=t.getEpochSecond()*1_000_000_000L+t.getNano(); }
        }
        System.out.println(chosen + "," + epoch + "," + best);
    }
}
