package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

import dev.bazaarscout.hud.logic.OrderEnds.End;
import dev.bazaarscout.hud.logic.OrderEnds.Reason;
import java.util.List;

final class OrderEndsTest {
    private OrderEndsTest() {}

    static void run() {
        long t0 = 1_700_000_000_000L;

        End chat = OrderEnds.chatFill("SELL:Bait:10.0:64#1", t0);
        check("chat fill is a fill", chat.reason() == Reason.FILLED && chat.filledAt() == t0, chat);
        check("chat fill is exact", chat.lastOpenAt() == chat.filledAt(), chat);

        End seen = OrderEnds.vanished("k", 0, 64, t0 + 5_000, t0, t0 + 60_000);
        check("vanished after seen filled", seen.reason() == Reason.FILLED && seen.filledAt() == t0 + 5_000 && seen.lastOpenAt() == t0, seen);

        End nearly = OrderEnds.vanished("k", 2, 64, 0, t0, t0 + 90_000);
        check("vanished nearly done counts as filled", nearly.reason() == Reason.FILLED && nearly.filledAt() == t0 + 90_000, nearly);
        check("its uncertainty spans since last open", nearly.filledAt() - nearly.lastOpenAt() == 90_000, nearly);

        End unknown = OrderEnds.vanished("k", 32, 64, 0, t0, t0 + 90_000);
        check("vanished half done is gone, not filled", unknown.reason() == Reason.GONE && unknown.filledAt() == 0, unknown);

        check("1 of 10 left is nearly done", OrderEnds.nearlyDone(1, 10), "");
        check("6 of 100 left is not", !OrderEnds.nearlyDone(6, 100), "");

        OrderEnds q = new OrderEnds();
        q.add(chat);
        q.add(OrderEnds.vanished(chat.key(), 0, 64, 0, 0, t0 + 1_000));
        check("fill kept over later vanish", q.pending().size() == 1 && q.pending().get(0).filledAt() == t0, q.pending());
        q.add(OrderEnds.cancelled(chat.key(), t0 + 2_000, t0));
        check("fill not replaced by cancel", q.pending().get(0).reason() == Reason.FILLED, q.pending());

        q.add(unknown);
        q.revive("k");
        check("revived order's gone end dropped", q.pending().size() == 1, q.pending());

        List<End> sent = q.pending();
        End late = OrderEnds.cancelled("other", t0 + 3_000, t0);
        q.add(late);
        q.ack(sent);
        check("ack keeps ends added after the upload", q.pending().equals(List.of(late)), q.pending());
    }
}
