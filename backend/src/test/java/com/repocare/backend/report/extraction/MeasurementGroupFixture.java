package com.repocare.backend.report.extraction;

import java.util.ArrayList;
import java.util.List;

/** Synthetic source evidence, unrelated to any patient report. */
public final class MeasurementGroupFixture {
    public static ExtractedPage inlineReferencePage(double scale, String... labels) {
        List<PositionedText> e = new ArrayList<>();
        add(e, "Differential", .05, .10, .13, scale, TextGranularity.TOKEN);
        add(e, "Relative", .30, .10, .06, scale, TextGranularity.TOKEN);
        add(e, "Count", .37, .10, .05, scale, TextGranularity.TOKEN);
        add(e, "%", .43, .10, .02, scale, TextGranularity.TOKEN);
        add(e, "Absolute", .50, .10, .07, scale, TextGranularity.TOKEN);
        add(e, "Count", .58, .10, .05, scale, TextGranularity.TOKEN);
        add(e, "x10^3/uL", .64, .10, .09, scale, TextGranularity.TOKEN);
        for (int i = 0; i < labels.length; i++) {
            double y = .16 + i * .04;
            add(e, labels[i], .05, y, .13, scale, TextGranularity.TOKEN);
            add(e, "54.7", .27, y, .035, scale, TextGranularity.TOKEN);
            add(e, "(40.0", .32, y, .05, scale, TextGranularity.TOKEN);
            add(e, "75.0", .39, y, .045, scale, TextGranularity.TOKEN);
            add(e, ")", .445, y, .01, scale, TextGranularity.TOKEN);
            add(e, "3.391", .50, y, .045, scale, TextGranularity.TOKEN);
            add(e, "(1.800", .56, y, .055, scale, TextGranularity.TOKEN);
            add(e, "7.000", .63, y, .055, scale, TextGranularity.TOKEN);
            add(e, ")", .70, y, .01, scale, TextGranularity.TOKEN);
        }
        String raw = "COMPLETE BLOOD COUNT\nHGB 12 g/dL 10-15\nWBC 6 10^3/uL 4-10\n"
                + "PLT 240 10^3/uL 150-400\n" + String.join("\n", labels);
        return new ExtractedPage(1, raw, new PageLayout(e));
    }

    public static ExtractedPage page(boolean reversed, double scale, TextGranularity granularity, String... labels) {
        List<PositionedText> e = new ArrayList<>();
        add(e, reversed ? "Absolute" : "Relative", .30, .1, .08, scale, granularity);
        add(e, reversed ? "K/u" : "%", .39, .1, .025, scale, granularity);
        add(e, "R.Range", .45, .1, .06, scale, granularity);
        add(e, reversed ? "Relative" : "Absolute", .65, .1, .08, scale, granularity);
        add(e, reversed ? "%" : "K/u", .74, .1, .025, scale, granularity);
        add(e, "R.Range", .80, .1, .06, scale, granularity);
        for (int i = 0; i < labels.length; i++) {
            double y = .15 + i * .04;
            add(e, labels[i], .04, y, .16, scale, granularity);
            add(e, ":", .28, y, .012, scale, granularity);
            add(e, reversed ? "3.2" : "52", .325, y, .03, scale, granularity);
            if (i == 0) add(e, "H", .38, y, .015, scale, granularity);
            add(e, reversed ? "1-3" : "20-50", .45, y, .06, scale, granularity);
            add(e, reversed ? "52" : "3.2", .675, y, .03, scale, granularity);
            add(e, "L", .73, y, .015, scale, granularity);
            add(e, reversed ? "20-50" : "4-6", .80, y, .06, scale, granularity);
        }
        return new ExtractedPage(1, "COMPLETE BLOOD COUNT\n" + String.join("\n", labels), new PageLayout(e));
    }
    private static void add(List<PositionedText> e, String text, double x, double y, double width,
            double scale, TextGranularity granularity) {
        e.add(new PositionedText("e" + e.size(), text,
                new BoundingBox(x*scale, y*scale, (x+width)*scale, (y+.012)*scale), granularity, null, null));
    }
}
