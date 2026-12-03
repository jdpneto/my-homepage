package com.davidneto.homepage.gallery.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class VideoMetadataExtractorTest {

    @TempDir Path tmp;

    @Test
    void parsesFfprobeJson() {
        String json = """
                {
                  "streams": [
                    {"codec_type": "video", "width": 1920, "height": 1080}
                  ],
                  "format": {
                    "duration": "12.345",
                    "tags": { "creation_time": "2018-04-12T15:30:00.000000Z" }
                  }
                }
                """;
        VideoMetadataExtractor x = new VideoMetadataExtractor((cmd) -> json);

        VideoMetadataExtractor.Result r = x.extract(Path.of("/dev/null"));
        assertThat(r.width()).isEqualTo(1920);
        assertThat(r.height()).isEqualTo(1080);
        assertThat(r.durationSeconds()).isEqualTo(12);
        assertThat(r.takenAt()).isEqualTo(LocalDateTime.of(2018, 4, 12, 15, 30, 0));
    }

    @Test
    void returnsNullsWhenJsonMissingFields() {
        VideoMetadataExtractor x = new VideoMetadataExtractor((cmd) -> "{}");
        VideoMetadataExtractor.Result r = x.extract(Path.of("/dev/null"));
        assertThat(r.width()).isNull();
        assertThat(r.height()).isNull();
        assertThat(r.durationSeconds()).isNull();
        assertThat(r.takenAt()).isNull();
    }

    @Test
    void emptyOutputReturnsAllNulls() {
        VideoMetadataExtractor x = new VideoMetadataExtractor((cmd) -> "");
        VideoMetadataExtractor.Result r = x.extract(Path.of("/dev/null"));
        assertThat(r.width()).isNull();
        assertThat(r.takenAt()).isNull();
    }

    @Test
    void restrictsFfprobeToMovFamilyDemuxerBeforeInput() {
        List<List<String>> seen = new ArrayList<>();
        new VideoMetadataExtractor((cmd) -> { seen.add(cmd); return "{}"; }).extract(Path.of("/media/v.mp4"));

        List<String> cmd = seen.getFirst();
        int wl = cmd.indexOf("-format_whitelist");
        assertThat(wl).isNotNegative();
        assertThat(cmd.get(wl + 1)).isEqualTo("mov,mp4,m4a,3gp,3g2,mj2");
        assertThat(wl).isLessThan(cmd.indexOf("/media/v.mp4"));
        assertThat(cmd).endsWith("/media/v.mp4");
    }

    @Test
    void realFfprobeRefusesNonMovContainerNamedMp4() throws Exception {
        assumeTrue(VideoPosterGeneratorTest.onPath("ffmpeg") && VideoPosterGeneratorTest.onPath("ffprobe"),
                "ffmpeg/ffprobe not on PATH");
        Path disguised = tmp.resolve("clip.mp4");
        VideoPosterGeneratorTest.run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i",
                "testsrc=size=320x240:rate=15:duration=1", "-c:v", "mjpeg", "-f", "matroska", disguised.toString());
        VideoMetadataExtractor.Result r = new VideoMetadataExtractor().extract(disguised);
        assertThat(r.width()).isNull();
        assertThat(r.durationSeconds()).isNull();
    }

    @Test
    void realFfprobeStillReadsMp4() throws Exception {
        assumeTrue(VideoPosterGeneratorTest.onPath("ffmpeg") && VideoPosterGeneratorTest.onPath("ffprobe"),
                "ffmpeg/ffprobe not on PATH");
        Path mp4 = tmp.resolve("clip.mp4");
        VideoPosterGeneratorTest.run("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i",
                "testsrc=size=320x240:rate=15:duration=2", "-c:v", "libx264", "-pix_fmt", "yuv420p", mp4.toString());
        VideoMetadataExtractor.Result r = new VideoMetadataExtractor().extract(mp4);
        assertThat(r.width()).isEqualTo(320);
        assertThat(r.height()).isEqualTo(240);
        assertThat(r.durationSeconds()).isEqualTo(2);
    }
}
