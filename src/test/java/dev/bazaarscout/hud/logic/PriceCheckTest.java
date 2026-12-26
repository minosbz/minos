package dev.bazaarscout.hud.logic;

import static dev.bazaarscout.hud.logic.OrderAnalysisTest.check;

import dev.bazaarscout.hud.logic.OrderAnalysis.Side;
import dev.bazaarscout.hud.logic.PriceCheck.Order;
import dev.bazaarscout.hud.logic.PriceCheck.Quote;
import java.io.StringReader;
import java.util.List;

final class PriceCheckTest {
    private PriceCheckTest() {}

    static void run() {
        check("buy confirm screen", PriceCheck.confirmSide("Confirm Buy Order") == Side.BUY, PriceCheck.confirmSide("Confirm Buy Order"));
        check("sell confirm screen", PriceCheck.confirmSide("Confirm Sell Offer") == Side.SELL, PriceCheck.confirmSide("Confirm Sell Offer"));
        check("instant buy isn't an order", PriceCheck.confirmSide("Confirm Instant Buy") == null, "matched");
        check("price menu loads prices", PriceCheck.settingUp("How much do you want to pay?") && !PriceCheck.settingUp("Your Bazaar Orders"), "wrong menus");

        Order typo = PriceCheck.parse(Side.BUY, List.of("\u00a78Bazaar", "", "\u00a77Price per unit: \u00a7615,000 coins", "",
            "\u00a77Order: \u00a7a5,000\u00a77x \u00a7aEnchanted Blaze Powder", "\u00a77Total price: \u00a7675,000,000 coins"));
        check("reads the confirm button", new Order(Side.BUY, "Enchanted Blaze Powder", 5000, 15000).equals(typo), typo);
        Order sell = PriceCheck.parse(Side.SELL, List.of("Price per unit: 335.2 coins", "Selling: 2,176x Enchanted Blaze Powder", "You earn: 1 coins"));
        check("reads a sell offer", new Order(Side.SELL, "Enchanted Blaze Powder", 2176, 335.2).equals(sell), sell);
        Order boxed = PriceCheck.parse(Side.BUY, List.of("Price per unit: 9 coins", "Order: 3x Exportable Carrots"));
        check("item names keep their x", boxed != null && boxed.item().equals("Exportable Carrots"), boxed);
        check("other tooltips aren't orders", PriceCheck.parse(Side.BUY, List.of("Loading...")) == null, "parsed");

        Quote blaze = new Quote(1300, 3353);
        check("the 15,000 typo is stopped", PriceCheck.mistyped(typo, blaze) == 3353, PriceCheck.mistyped(typo, blaze));
        check("1,500 goes through", PriceCheck.mistyped(new Order(Side.BUY, "x", 5000, 1500), blaze) == 0, "stopped");
        check("just over instant buy is stopped", PriceCheck.mistyped(new Order(Side.BUY, "x", 1, 3353.1), blaze) == 3353, "went through");
        check("exactly instant buy goes through", PriceCheck.mistyped(new Order(Side.BUY, "x", 5000, 3353), blaze) == 0, "stopped");
        check("64 melons at 1,000 with instant buy at 900 are stopped", PriceCheck.mistyped(new Order(Side.BUY, "x", 64, 1000), new Quote(45, 900)) == 900, "went through");
        check("a missing digit on a sell is stopped", PriceCheck.mistyped(new Order(Side.SELL, "x", 2176, 335), blaze) == 1300, "went through");
        check("a normal sell goes through", PriceCheck.mistyped(new Order(Side.SELL, "x", 2176, 3352), blaze) == 0, "stopped");
        check("just under instant sell is stopped", PriceCheck.mistyped(new Order(Side.SELL, "x", 1, 1299.9), blaze) == 1300, "went through");
        check("no price, no stop", PriceCheck.mistyped(typo, null) == 0 && PriceCheck.mistyped(typo, new Quote(1300, 0)) == 0, "stopped");
        check("coins", PriceCheck.coins(15000).equals("15,000") && PriceCheck.coins(3352.6).equals("3,352.6"), PriceCheck.coins(3352.6));

        String json = "{\"success\":true,\"lastUpdated\":1,\"products\":{\"A\":{\"product_id\":\"A\",\"sell_summary\":[{\"amount\":5,\"pricePerUnit\":10.5,\"orders\":1},"
            + "{\"amount\":5,\"pricePerUnit\":9,\"orders\":1}],\"buy_summary\":[{\"amount\":5,\"pricePerUnit\":20,\"orders\":1}],\"quick_status\":{\"sellPrice\":1}},"
            + "\"B\":{\"sell_summary\":[],\"buy_summary\":[]}}}";
        try {
            var quotes = HypixelBazaar.quotes(new StringReader(json));
            check("best prices of every product", new Quote(10.5, 20).equals(quotes.get("A")) && new Quote(0, 0).equals(quotes.get("B")), quotes);
        } catch (java.io.IOException e) {
            check("best prices of every product", false, e);
        }
    }
}
