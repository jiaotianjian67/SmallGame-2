package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;

final class SpeciesBoundary {
    public static void main(String[] args) throws Exception {
        var loader = new Packs(Path.of("."));
        String report = loader.reload();
        var original = loader.all().get("doghunt");
        assert original != null && original.version().equals("1.3.0") : report;
        for (String name : args) {
            Files.copy(Path.of(name + ".zip"), Path.of("packs/doghunt.zip"), StandardCopyOption.REPLACE_EXISTING);
            report = loader.reload();
            assert report.contains("失败 1") && loader.all().get("doghunt").hash().equals(original.hash()) : report;
            String reason = name.equals("pick300") ? "pickPercent 范围 100..200" : "不支持的目标物种";
            assert report.contains(reason) : report;
            System.out.println(name + " rejected as expected, 1.3.0 retained");
        }
    }
}
