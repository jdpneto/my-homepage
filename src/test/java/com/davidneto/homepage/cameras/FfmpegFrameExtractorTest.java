package com.davidneto.homepage.cameras;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class FfmpegFrameExtractorTest {

    @TempDir Path tmp;

    @Test
    void commandForcesMovDemuxerBeforeInput() {
        Path mp4 = Path.of("/clips/a.mp4");
        Path jpg = Path.of("/thumbs/a.jpg");
        for (boolean seek : new boolean[]{true, false}) {
            List<String> cmd = FfmpegFrameExtractor.command(mp4, jpg, seek);
            int f = cmd.indexOf("-f");
            int i = cmd.indexOf("-i");
            assertThat(f).isNotNegative();
            assertThat(cmd.get(f + 1)).isEqualTo("mov");
            assertThat(f).isLessThan(i);
            assertThat(cmd.get(i + 1)).isEqualTo(mp4.toString());
            assertThat(cmd).endsWith(jpg.toString());
            assertThat(cmd.contains("-ss")).isEqualTo(seek);
        }
    }

    @Test
    void realFfmpegRefusesNonMovContainerNamedMp4() throws Exception {
        assumeTrue(ClipThumbnailerTest.onPath("ffmpeg"), "ffmpeg not on PATH");
        Path disguised = tmp.resolve("clip.mp4");
        ClipThumbnailerTest.run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i",
                "testsrc=size=320x240:rate=15:duration=2", "-c:v", "mjpeg", "-f", "matroska", disguised.toString());
        assertThatThrownBy(() -> new FfmpegFrameExtractor().extract(disguised, tmp.resolve("out.jpg")))
                .isInstanceOf(IOException.class);
    }
}
