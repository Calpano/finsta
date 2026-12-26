package com.calpano.finsta.plantuml;

import com.calpano.finsta.Fsm;
import com.calpano.finsta.FsmDefinition;
import net.sourceforge.plantuml.FileFormat;
import net.sourceforge.plantuml.FileFormatOption;
import net.sourceforge.plantuml.SourceStringReader;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/** Draws state diagrams as SVG. Needs no Graphviz, as PlantUML brings a layouter. */
public final class FsmDiagrams {

    private FsmDiagrams() {
    }

    public static String svg(FsmDefinition<?, ?> definition) {
        return render(definition.toPlantUml());
    }

    /** With the current state highlighted. */
    public static String svg(Fsm<?, ?> fsm) {
        return render(fsm.toPlantUml());
    }

    private static String render(String plantUml) {
        String source = plantUml.replaceFirst("\n", "\n!pragma layout smetana\n");
        ByteArrayOutputStream svg = new ByteArrayOutputStream();
        try {
            new SourceStringReader(source).outputImage(svg, new FileFormatOption(FileFormat.SVG));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return svg.toString(StandardCharsets.UTF_8);
    }

}
