package com.davidneto.homepage.gallery.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class VideoPosterGeneratorTest {

    @TempDir Path tmp;

    @Test
    void writesPosterByCallingFfmpegRunnerWithExpectedArgs() throws Exception {
        Path src = tmp.resolve("v.mp4");
        Files.write(src, new byte[]{0});
        Path out = tmp.resolve("poster.jpg");

        VideoPosterGenerator gen = new VideoPosterGenerator((args) -> {
            // First-frame extract (no -ss seek, more reliable for short clips).
            assertThat(args).contains("-frames:v", "1");
            assertThat(args).doesNotContain("-ss");
            assertThat(args).endsWith(out.toString());
            BufferedImage img = new BufferedImage(640, 480, BufferedImage.TYPE_INT_RGB);
            ImageIO.write(img, "jpg", out.toFile());
        });

        gen.writePoster(src, out);
        assertThat(Files.exists(out)).isTrue();
        BufferedImage img = ImageIO.read(out.toFile());
        assertThat(img.getWidth()).isEqualTo(640);
    }

    @Test
    void throwsWhenFfmpegExitsZeroButProducesNoOutput() throws Exception {
        Path src = tmp.resolve("v.mp4");
        Files.write(src, new byte[]{0});
        Path out = tmp.resolve("missing-poster.jpg");

        // Simulate ffmpeg exiting cleanly without writing the output (the
        // failure mode that produced ImageIO "Can't read input file!" before).
        VideoPosterGenerator gen = new VideoPosterGenerator((args) -> { /* no-op */ });

        assertThatThrownBy(() -> gen.writePoster(src, out))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("produced no poster output");
    }

    @Test
    void restrictsFfmpegToMovFamilyDemuxerBeforeInput() throws Exception {
        Path src = tmp.resolve("v.mp4");
        Files.write(src, new byte[]{0});
        Path out = tmp.resolve("poster.jpg");
        List<List<String>> seen = new ArrayList<>();

        new VideoPosterGenerator((args) -> {
            seen.add(args);
            ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "jpg", out.toFile());
        }).writePoster(src, out);

        List<String> args = seen.getFirst();
        int wl = args.indexOf("-format_whitelist");
        assertThat(wl).isNotNegative();
        assertThat(args.get(wl + 1)).isEqualTo("mov,mp4,m4a,3gp,3g2,mj2");
        assertThat(wl).isLessThan(args.indexOf("-i"));
    }

    @Test
    void realFfmpegRefusesNonMovContainerNamedMp4() throws Exception {
        assumeTrue(onPath("ffmpeg"), "ffmpeg not on PATH");
        Path disguised = tmp.resolve("clip.mp4");
        run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc=size=320x240:rate=15:duration=1",
                "-c:v", "mjpeg", "-f", "matroska", disguised.toString());
        assertThatThrownBy(() -> new VideoPosterGenerator().writePoster(disguised, tmp.resolve("p/poster.jpg")))
                .isInstanceOf(IOException.class);
    }

    @Test
    void realFfmpegStillMakesPosterFromMp4() throws Exception {
        assumeTrue(onPath("ffmpeg"), "ffmpeg not on PATH");
        Path mp4 = tmp.resolve("clip.mp4");
        run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc=size=320x240:rate=15:duration=1",
                "-c:v", "libx264", "-pix_fmt", "yuv420p", mp4.toString());
        Path out = tmp.resolve("p/poster.jpg");
        new VideoPosterGenerator().writePoster(mp4, out);
        assertThat(ImageIO.read(out.toFile())).isNotNull();
    }

    static boolean onPath(String exe) {
        try {
            return new ProcessBuilder(exe, "-version").redirectErrorStream(true).start().waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    static void run(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        if (p.waitFor() != 0) throw new IllegalStateException(out);
    }
}
