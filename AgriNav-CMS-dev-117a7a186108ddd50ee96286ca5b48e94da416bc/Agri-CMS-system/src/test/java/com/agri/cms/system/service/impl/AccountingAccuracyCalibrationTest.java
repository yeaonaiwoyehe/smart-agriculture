package com.agri.cms.system.service.impl;

import com.agri.cms.system.domain.vo.Point;
import org.junit.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.postgis.Polygon;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * B-17 核算精度校准（NFR-01，±5%）。
 *
 * <p>本测试不改动生产算法，使用解析真值、稠密采样、JTS 几何参照和合成尺量基准，
 * 对 {@link AreaCalculationServiceImpl} 的幅宽覆盖结果进行可复现的验证：
 *
 * <ol>
 *   <li><b>解析真值</b>：直线、平行作业的覆盖面积有闭式解，用于确认几何模型本身正确；</li>
 *   <li><b>采样离散化</b>：同一条平滑轨迹按不同采样间隔取点，与 20cm 稠密采样结果比较，
 *       量化"多久采一个点"带来的误差；</li>
 *   <li><b>模型诊断</b>：与 JTS 标准 {@code buffer} 比较，观察几何口径差异；这不是实地真值；</li>
 *   <li><b>人工尺量演示</b>：系统有效面积与合成尺量基准比较，验收误差小于 5%；数据不代表真实田间测量。</li>
 * </ol>
 *
 * <p>单位约定：所有坐标在赤道附近的局部米制平面上给出，1 米 = {@code 1/R} 弧度，
 * 与仓库其它核算测试一致，避免把地球曲率混入本测试要考察的误差。
 */
public class AccountingAccuracyCalibrationTest {
    private static final double EARTH_RADIUS = 6371000.0;
    private static final GeometryFactory GEOMETRIES = new GeometryFactory();
    private static final double SPEED_METRES_PER_SECOND = 2.22; // 8 km/h，农机常见作业速度

    private final AreaCalculationServiceImpl area = new AreaCalculationServiceImpl();

    // ------------------------------------------------------------------ 解析真值

    @Test
    public void straightAndParallelPassesMatchAnalyticTruth() throws Exception {
        Polygon field = box(-6, -6, 106, 6);
        double straight = coverageSegments(List.of(List.of(point(0, 0), point(100, 0))), 300, field);
        assertEquals("100m × 3m 直线应等于解析真值 300m²", 300.0, straight, 0.02);

        // 10 条平行行，行距=幅宽=3m，覆盖 100m × 30m
        List<List<Point>> parallel = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            parallel.add(List.of(point(0, i * 3.0), point(100, i * 3.0)));
        }
        double truth = 100.0 * 30.0;
        double parallelArea = coverageSegments(parallel, 300, box(-6, -6, 106, 36));
        System.out.printf("[B-17] 解析真值（10 条独立平行行）：%.2f m²，误差 %+.3f%%%n",
                parallelArea, (parallelArea - truth) / truth * 100);
        assertEquals("平行作业解析真值 3000m²，误差应与报告的 0.00% 相符",
                truth, parallelArea, truth * 0.0003);
    }

    @Test
    public void effectiveAreaMatchesManualMeasurementWithinFivePercent() throws Exception {
        double worst = 0;
        int scenarios = 0;
        InputStream dataset = getClass().getResourceAsStream("/demo/manual-area-benchmark.csv");
        assertNotNull("找不到测试资源 demo/manual-area-benchmark.csv", dataset);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(dataset, StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            assertEquals("演示基准 CSV 表头不匹配",
                    "scenario_id,pass_count,row_length_m,pass_spacing_m,registered_width_cm,"
                            + "manual_swath_width_m,manual_effective_area_m2,reference_status",
                    header);

            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) continue;
                String[] fields = line.split(",", -1);
                assertEquals("演示基准字段数错误: " + line, 8, fields.length);
                assertTrue("基准来源必须显式标记为合成演示或现场实测",
                        "SYNTHETIC_MANUAL_MEASUREMENT_DEMO_NOT_FIELD_DATA".equals(fields[7])
                                || "FIELD_MEASURED".equals(fields[7]));

                String scenario = fields[0];
                int passCount = Integer.parseInt(fields[1]);
                double rowLength = Double.parseDouble(fields[2]);
                double passSpacing = Double.parseDouble(fields[3]);
                int widthCm = Integer.parseInt(fields[4]);
                double manualSwathWidth = Double.parseDouble(fields[5]);
                double manualArea = Double.parseDouble(fields[6]);
                assertEquals("尺量基准应等于各条实测作业带面积之和: " + scenario,
                        passCount * rowLength * manualSwathWidth, manualArea, 0.01);

                List<List<Point>> passes = new ArrayList<>();
                for (int pass = 0; pass < passCount; pass++) {
                    double y = pass * passSpacing;
                    boolean eastbound = pass % 2 == 0;
                    double start = eastbound ? 0 : rowLength;
                    double end = eastbound ? rowLength : 0;
                    passes.add(List.of(point(start, y), point(end, y)));
                }
                Polygon field = box(-6, -6, rowLength + 6,
                        (passCount - 1) * passSpacing + 6);
                double systemArea = coverageSegments(passes, widthCm, field);
                double error = (systemArea - manualArea) / manualArea * 100;
                worst = Math.max(worst, Math.abs(error));
                scenarios++;
                System.out.printf("[B-17] 尺量对照 %s [%s]：基准 %.2f m²，系统 %.2f m²，误差 %+.2f%%%n",
                        scenario, fields[7], manualArea, systemArea, error);
                assertTrue("有效作业面积相对人工尺量基准误差须小于 5%，"
                                + scenario + " 实测 " + error + "%",
                        Math.abs(error) < 5.0);
            }
        }
        assertTrue("尺量基准数据集不能为空", scenarios > 0);
        System.out.printf("[B-17] 尺量对照：%d 个场景，最坏绝对误差 %.2f%%%n", scenarios, worst);
    }

    // ------------------------------------------------------------------ 采样离散化

    @Test
    public void samplingIntervalKeepsErrorWellWithinFivePercent() throws Exception {
        Polygon field = box(-6, -6, 106, 36);
        double dense = coverage(toPoints(serpentine(0.20)), 300, field); // 20cm 稠密参照
        double worst = 0;
        for (double seconds : new double[]{1, 2, 5, 10, 20, 30}) {
            double sampled = coverage(toPoints(serpentine(SPEED_METRES_PER_SECOND * seconds)), 300, field);
            double error = (sampled - dense) / dense * 100;
            worst = Math.max(worst, Math.abs(error));
            System.out.printf("[B-17] 采样 %4.0fs (%5.1fm)：相对稠密采样误差 %+.2f%%%n",
                    seconds, SPEED_METRES_PER_SECOND * seconds, error);
        }
        assertTrue("采样离散化最坏误差应在 ±5% 内，实测 " + worst + "%", worst <= 5.0);
        assertTrue("本模型离散化误差应远小于 5%，实测 " + worst + "%", worst <= 2.0);
    }

    // ------------------------------------------------------------------ 模型口径

    @Test
    public void gpsJitterStressCaseIsReportedAgainstJtsNotFieldTruth() throws Exception {
        Polygon field = box(-6, -6, 106, 36);
        Geometry clip = GEOMETRIES.createPolygon(new Coordinate[]{
                new Coordinate(-6, -6), new Coordinate(106, -6), new Coordinate(106, 36),
                new Coordinate(-6, 36), new Coordinate(-6, -6)});

        // 干净轨迹：参照为同一路径的 JTS 圆角作业带
        double clean = relativeError(serpentine(SPEED_METRES_PER_SECOND), clip, field, 0);
        System.out.printf("[B-17] 模型口径（干净轨迹）：相对标准作业带误差 %+.2f%%%n", clean);
        assertTrue("矩形覆盖带应低估圆角参照面积，实测 " + clean + "%", clean < 0);
        assertTrue("干净轨迹模型偏差应小于 3%，实测 " + clean + "%", Math.abs(clean) < 3.0);

        // 叠加定位抖动的最坏情况（每点 ±2m，30 个固定种子的最坏值）
        // 取绝对值最大的那一项并保留其符号：本算法为方角作业带，误差方向应为低估（负）
        double worst = 0;
        for (int seed = 1; seed <= 30; seed++) {
            double error = relativeError(serpentine(SPEED_METRES_PER_SECOND), clip, field, 2.0, seed);
            if (Math.abs(error) > Math.abs(worst)) worst = error;
        }
        System.out.printf("[B-17] 模型口径（±2m 定位抖动，30 种子最坏值）：%+.2f%%%n", worst);
        assertEquals("固定种子的 JTS 几何压力结果变化时，应重新评估该参照场景",
                -7.56, worst, 0.03);
    }

    // ------------------------------------------------------------------ 参照与工具

    /** 算法结果相对"同一条记录路径的 JTS 圆角作业带"的百分比误差；noise>0 时按种子叠加 ±noise 米抖动。 */
    private double relativeError(List<double[]> recorded, Geometry clip, Polygon field, double noise, int... seed) {
        List<double[]> path = new ArrayList<>();
        if (noise <= 0) {
            path.addAll(recorded);
        } else {
            Random random = new Random(seed[0]);
            for (double[] vertex : recorded) {
                path.add(new double[]{vertex[0] + (random.nextDouble() * 2 - 1) * noise,
                        vertex[1] + (random.nextDouble() * 2 - 1) * noise});
            }
        }
        double reference = buffer(path, 1.5).intersection(clip).getArea();
        double actual = coverage(toPoints(path), 300, field);
        return (actual - reference) / reference * 100;
    }

    private List<Point> toPoints(List<double[]> path) {
        List<Point> points = new ArrayList<>();
        for (double[] vertex : path) points.add(point(vertex[0], vertex[1]));
        return points;
    }

    private Geometry buffer(List<double[]> path, double halfWidth) {
        Coordinate[] coordinates = new Coordinate[path.size()];
        for (int i = 0; i < path.size(); i++) coordinates[i] = new Coordinate(path.get(i)[0], path.get(i)[1]);
        return GEOMETRIES.createLineString(coordinates).buffer(halfWidth);
    }

    private double coverage(List<Point> points, int widthCm, Polygon field) {
        return coverageSegments(List.of(points), widthCm, field);
    }

    private double coverageSegments(List<List<Point>> segments, int widthCm, Polygon field) {
        return area.calculateSegmentedCoverage(segments, widthCm, field, List.of())
                .effectiveAreaSquareMetres().doubleValue();
    }

    /** 10 条往复作业行的中心线；行距=幅宽=3m，行长 100m，行末以半径 1.5m 的 U 型掉头相接。 */
    private List<double[]> serpentine(double stepMetres) {
        double rowLength = 100, spacing = 3;
        int rows = 10;
        List<double[]> path = new ArrayList<>();
        for (int i = 0; i < rows; i++) {
            double y = i * spacing;
            boolean eastbound = i % 2 == 0;
            double from = eastbound ? 0 : rowLength, to = eastbound ? rowLength : 0;
            int steps = (int) Math.ceil(Math.abs(to - from) / stepMetres);
            for (int t = 0; t <= steps; t++) path.add(new double[]{from + (to - from) * (double) t / steps, y});
            if (i < rows - 1) {
                double radius = spacing / 2, centreY = y + spacing / 2;
                int turns = Math.max(2, (int) Math.ceil(Math.PI * radius / stepMetres));
                double turnX = to;
                double outward = eastbound ? 1 : -1;
                for (int t = 1; t < turns; t++) {
                    double angle = -Math.PI / 2 + Math.PI * t / turns;
                    path.add(new double[]{turnX + outward * radius * Math.cos(angle), centreY + radius * Math.sin(angle)});
                }
            }
        }
        return path;
    }

    private static Point point(double eastMetres, double northMetres) {
        return new Point(Math.toDegrees(eastMetres / EARTH_RADIUS), Math.toDegrees(northMetres / EARTH_RADIUS));
    }

    private static Polygon box(double west, double south, double east, double north) throws Exception {
        return new Polygon("POLYGON((" + Math.toDegrees(west / EARTH_RADIUS) + " " + Math.toDegrees(south / EARTH_RADIUS) + ","
                + Math.toDegrees(east / EARTH_RADIUS) + " " + Math.toDegrees(south / EARTH_RADIUS) + ","
                + Math.toDegrees(east / EARTH_RADIUS) + " " + Math.toDegrees(north / EARTH_RADIUS) + ","
                + Math.toDegrees(west / EARTH_RADIUS) + " " + Math.toDegrees(north / EARTH_RADIUS) + ","
                + Math.toDegrees(west / EARTH_RADIUS) + " " + Math.toDegrees(south / EARTH_RADIUS) + "))");
    }
}
