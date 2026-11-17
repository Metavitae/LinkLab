import com.metavitae.linklab.stage.*;
import java.nio.file.*;

/** Laptop run of the broadcast page (same code as the phone): java StageMain <assets dir> [saved-race.ssr] */
public class StageMain {
    public static void main(String[] a) throws Exception {
        Path assets = Paths.get(a[0]);
        Stage st = new Stage(name -> { try { return Files.readAllBytes(assets.resolve(name)); } catch (Exception e) { return null; } });
        st.add(new FakeFeeds.Marbles()); st.add(new FakeFeeds.Arena()); st.add(SsgpFeed.live());
        if (a.length > 1) st.add(SsgpFeed.saved(Files.readAllBytes(Paths.get(a[1])), "saved race"));
        System.out.println("broadcast page on http://localhost:" + Stage.PORT);
        while (true) { Thread.sleep(5000); System.out.println(st.summary() + " · served " + st.served); }
    }
}
