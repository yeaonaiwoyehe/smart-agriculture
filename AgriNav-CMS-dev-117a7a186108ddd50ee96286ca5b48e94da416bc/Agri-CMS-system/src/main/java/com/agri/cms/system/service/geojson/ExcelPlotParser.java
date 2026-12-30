package com.agri.cms.system.service.geojson;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.PrecisionModel;
import org.locationtech.jts.operation.valid.IsValidOp;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Excel 地块导入解析器（面向普通业务用户）：
 * 一行一块地，支持两种定位方式：
 * 1) 中心经度 + 中心纬度 + 面积(亩)：自动生成近似矩形，适合快速演示；
 * 2) 边界坐标：经度,纬度;经度,纬度;...（至少 3 个拐点，自动闭合），适合精确边界。
 * 同时填写时以边界坐标为准。校验通过后复用 GeoJsonLandPlotImportService 的事务写入。
 */
@Component
public class ExcelPlotParser {

    public static final int MAX_BYTES = 10 * 1024 * 1024;
    public static final int MAX_ROWS = 1000;
    private static final int MAX_POSITIONS = 100000;
    private final GeometryFactory factory = new GeometryFactory(new PrecisionModel(), 4326);

    public GeoJsonImportResult parse(InputStream input, boolean dryRun) {
        if (input == null) throw new IllegalArgumentException("请选择 Excel 文件");
        GeoJsonImportResult result = new GeoJsonImportResult(dryRun);
        DataFormatter formatter = new DataFormatter(Locale.ROOT);
        try (Workbook workbook = WorkbookFactory.create(input)) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new IllegalArgumentException("Excel 中没有工作表");
            }
            Sheet sheet = workbook.getSheetAt(0);
            HeaderRow header = findHeader(sheet, formatter);
            if (header == null) {
                throw new IllegalArgumentException("未识别到表头，请使用下载的 Excel 示例模板（需包含：地块编号、地块名称、地址、地块类型、中心经度、中心纬度、面积(亩)、边界坐标）");
            }
            header.validate();
            Map<String, GeoJsonImportResult.Item> codes = new HashMap<>();
            int dataIndex = 0;
            int positions = 0;
            for (int r = header.rowIndex + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || isBlankRow(row, header, formatter)) continue;
                if (++dataIndex > MAX_ROWS) {
                    throw new IllegalArgumentException("每次需导入 1 至 " + MAX_ROWS + " 个地块");
                }
                String code = null;
                String name = null;
                String address = null;
                String landType = null;
                try {
                    code = required(text(row, header.plotCode, formatter), "地块编号", 64);
                    name = required(text(row, header.landName, formatter), "地块名称", 100);
                    address = required(text(row, header.address, formatter), "地址", 255);
                    landType = optional(text(row, header.landType, formatter), "地块类型", 50);
                    if (landType == null) landType = "普通地";
                    if ("插花地".equals(landType)) {
                        throw new IllegalArgumentException("插花地需单独维护排除区域，Excel 导入请选择普通地块");
                    }
                    String boundaryRaw = text(row, header.boundary, formatter);
                    Polygon polygon;
                    if (boundaryRaw != null && !boundaryRaw.isBlank()) {
                        polygon = parseBoundary(boundaryRaw);
                        positions += polygon.getNumPoints();
                        if (positions > MAX_POSITIONS) {
                            throw new IllegalArgumentException("文件累计坐标点超过 100000 个");
                        }
                    } else {
                        Double lon = parseNumber(text(row, header.centerLon, formatter), "中心经度");
                        Double lat = parseNumber(text(row, header.centerLat, formatter), "中心纬度");
                        Double area = parseNumber(text(row, header.areaMu, formatter), "面积(亩)");
                        if (lon == null || lat == null || area == null) {
                            throw new IllegalArgumentException("请填写边界坐标，或同时填写中心经度、中心纬度和面积(亩)");
                        }
                        polygon = rectangle(lon, lat, area);
                        positions += polygon.getNumPoints();
                    }
                    if (!polygon.isValid() || polygon.getArea() <= 0) {
                        throw new IllegalArgumentException("边界自相交、退化或几何无效");
                    }
                    if (polygon.getEnvelopeInternal().getWidth() >= 180) {
                        throw new IllegalArgumentException("不支持跨日期变更线的地块，请先拆分");
                    }
                    GeoJsonImportResult.Item item = new GeoJsonImportResult.Item(
                            dataIndex, code, name, "READY", "文件校验通过，尚未检查库内编码");
                    GeoJsonImportResult.Item previous = codes.putIfAbsent(code, item);
                    if (previous != null) {
                        previous.invalid("文件内地块编号重复：" + code);
                        item.invalid("文件内地块编号重复：" + code);
                    }
                    result.getItems().add(item);
                    if ("READY".equals(item.getStatus())) {
                        result.getPlots().add(new ParsedGeoJsonPlot(
                                dataIndex, code, name, address, landType, polygon, "EXCEL"));
                    }
                } catch (IllegalArgumentException invalid) {
                    result.getItems().add(new GeoJsonImportResult.Item(
                            dataIndex, code, name, "INVALID", invalid.getMessage()));
                }
            }
            if (dataIndex == 0) {
                throw new IllegalArgumentException("Excel 中没有可导入的地块数据，请使用下载的示例模板填写");
            }
            return result;
        } catch (IllegalArgumentException invalid) {
            throw invalid;
        } catch (Exception failure) {
            throw new IllegalArgumentException("无法读取 Excel 文件，请确认是 .xlsx/.xls 格式、未损坏且未加密；" + failure.getMessage(), failure);
        }
    }

    private HeaderRow findHeader(Sheet sheet, DataFormatter formatter) {
        int last = Math.min(sheet.getLastRowNum(), 15);
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            HeaderRow header = new HeaderRow(r);
            int lastCell = Math.min(row.getLastCellNum(), 40);
            for (int c = 0; c < lastCell; c++) {
                String raw = normalize(formatter.formatCellValue(row.getCell(c)));
                if (raw.isEmpty()) continue;
                if (header.plotCode == null && (raw.contains("地块编号") || raw.contains("地块编码") || raw.equals("编号") || raw.contains("plotcode"))) {
                    header.plotCode = c;
                } else if (header.landName == null && (raw.contains("地块名称") || raw.contains("地块名") || raw.equals("名称") || raw.contains("landname"))) {
                    header.landName = c;
                } else if (header.address == null && (raw.contains("地址") || raw.contains("所在地") || raw.contains("address"))) {
                    header.address = c;
                } else if (header.landType == null && (raw.contains("地块类型") || raw.contains("类型") || raw.contains("landtype"))) {
                    header.landType = c;
                } else if (header.boundary == null && (raw.contains("边界") || raw.contains("多边形") || raw.contains("坐标") && !raw.contains("经") && !raw.contains("纬") || raw.contains("boundary"))) {
                    header.boundary = c;
                } else if (header.centerLon == null && (raw.contains("中心经度") || raw.equals("经度") || raw.contains("lon") || raw.contains("longitude"))) {
                    header.centerLon = c;
                } else if (header.centerLat == null && (raw.contains("中心纬度") || raw.equals("纬度") || raw.contains("lat") || raw.contains("latitude"))) {
                    header.centerLat = c;
                } else if (header.areaMu == null && (raw.contains("面积") || raw.contains("areamu") || raw.equals("area"))) {
                    header.areaMu = c;
                }
            }
            if (header.plotCode != null && header.landName != null) return header;
        }
        return null;
    }

    private static final class HeaderRow {
        final int rowIndex;
        Integer plotCode, landName, address, landType, centerLon, centerLat, areaMu, boundary;

        HeaderRow(int rowIndex) { this.rowIndex = rowIndex; }

        void validate() {
            List<String> missing = new ArrayList<>();
            if (plotCode == null) missing.add("地块编号");
            if (landName == null) missing.add("地块名称");
            if (address == null) missing.add("地址");
            boolean canLocateByCenter = centerLon != null && centerLat != null && areaMu != null;
            if (boundary == null && !canLocateByCenter) {
                missing.add("定位信息（边界坐标，或中心经度+中心纬度+面积(亩)）");
            }
            if (!missing.isEmpty()) {
                throw new IllegalArgumentException("Excel 表头缺少：" + String.join("、", missing)
                        + "；请下载并使用示例模板（第 1 行表头不要改名/删除）");
            }
        }
    }

    private boolean isBlankRow(Row row, HeaderRow header, DataFormatter formatter) {
        for (Integer idx : new Integer[]{header.plotCode, header.landName, header.address, header.landType,
                header.boundary, header.centerLon, header.centerLat, header.areaMu}) {
            if (idx != null) {
                String v = text(row, idx, formatter);
                if (v != null && !v.isBlank()) return false;
            }
        }
        return true;
    }

    private String text(Row row, Integer column, DataFormatter formatter) {
        if (row == null || column == null) return null;
        Cell cell = row.getCell(column);
        if (cell == null) return null;
        String value = formatter.formatCellValue(cell);
        return value == null ? null : value.trim();
    }

    private String required(String value, String label, int limit) {
        String v = optional(value, label, limit);
        if (v == null) throw new IllegalArgumentException("缺少" + label);
        return v;
    }

    private String optional(String value, String label, int limit) {
        if (value == null || value.isBlank()) return null;
        if (value.length() > limit) {
            throw new IllegalArgumentException(label + "不能超过 " + limit + " 个字符");
        }
        return value;
    }

    private Double parseNumber(String raw, String label) {
        if (raw == null || raw.isBlank()) return null;
        try {
            double v = Double.parseDouble(raw.replace(",", "").trim());
            if (!Double.isFinite(v)) throw new NumberFormatException();
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(label + "必须是数字，当前为：" + raw);
        }
    }

    private Polygon parseBoundary(String raw) {
        String trimmed = raw.trim();
        // 兼容直接粘贴 WKT（可由「地图描边」生成），不规则地块也走这里
        if (trimmed.regionMatches(true, 0, "POLYGON", 0, 7)) {
            return parseWktBoundary(trimmed);
        }
        String[] chunks = trimmed.split("[;；\\n\\r]+");
        List<Coordinate> coords = new ArrayList<>();
        for (String chunk : chunks) {
            if (chunk == null || chunk.isBlank()) continue;
            String[] pair = chunk.trim().split("[,，\\s]+");
            if (pair.length < 2) {
                throw new IllegalArgumentException("边界坐标格式应为「经度,纬度;经度,纬度;...」，至少 3 个拐点");
            }
            double lon;
            double lat;
            try {
                lon = Double.parseDouble(pair[0]);
                lat = Double.parseDouble(pair[1]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("边界坐标中存在非数字：" + chunk.trim());
            }
            if (!Double.isFinite(lon) || !Double.isFinite(lat) || lon < -180 || lon > 180 || lat < -90 || lat > 90) {
                throw new IllegalArgumentException("边界坐标经纬度越界，必须使用 WGS84（经度,纬度）");
            }
            coords.add(new Coordinate(lon, lat));
        }
        return buildPolygon(coords);
    }

    /** 支持无内环的 POLYGON((lng lat, lng lat, ...))，拐点坐标与分号格式同样按 WGS84 校验。 */
    private Polygon parseWktBoundary(String raw) {
        String inner = raw
                .replaceFirst("(?is)^POLYGON\\s*\\(\\s*\\(", "")
                .replaceFirst("(?is)\\)\\s*\\)\\s*$", "")
                .trim();
        if (inner.contains("(") || inner.contains(")")) {
            throw new IllegalArgumentException("边界 WKT 仅支持无内环的单一多边形；多面或带空洞请拆分后分行导入");
        }
        List<Coordinate> coords = new ArrayList<>();
        for (String chunk : inner.split(",")) {
            if (chunk == null || chunk.isBlank()) continue;
            String[] pair = chunk.trim().split("\\s+");
            if (pair.length < 2) {
                throw new IllegalArgumentException("边界 WKT 格式应为 POLYGON((经度 纬度, 经度 纬度, ...))");
            }
            double lon;
            double lat;
            try {
                lon = Double.parseDouble(pair[0]);
                lat = Double.parseDouble(pair[1]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("边界 WKT 中存在非数字：" + chunk.trim());
            }
            if (!Double.isFinite(lon) || !Double.isFinite(lat) || lon < -180 || lon > 180 || lat < -90 || lat > 90) {
                throw new IllegalArgumentException("边界 WKT 经纬度越界，必须使用 WGS84（经度 纬度）");
            }
            coords.add(new Coordinate(lon, lat));
        }
        return buildPolygon(coords);
    }

    private Polygon buildPolygon(List<Coordinate> coords) {
        if (coords.size() < 3) {
            throw new IllegalArgumentException("边界坐标至少需要 3 个拐点");
        }
        if (!coords.get(0).equals2D(coords.get(coords.size() - 1))) {
            coords.add(coords.get(0).copy());
        }
        if (coords.size() > 2000) {
            throw new IllegalArgumentException("单个地块边界拐点过多，请简化或拆分");
        }
        Polygon polygon = factory.createPolygon(coords.toArray(new Coordinate[0]));
        if (!new IsValidOp(polygon).isValid() || polygon.getArea() <= 0) {
            throw new IllegalArgumentException("边界自相交、退化或几何无效");
        }
        return polygon;
    }

    /**
     * 中心点 + 面积生成近似正方形（15 亩 ≈ 100m × 100m）；仅用于快速导入/演示，精确边界请填边界坐标或使用 GeoJSON/Shapefile。
     */
    private Polygon rectangle(double lon, double lat, double areaMu) {
        if (lon < -180 || lon > 180 || lat < -85 || lat > 85) {
            throw new IllegalArgumentException("中心经纬度越界，必须使用 WGS84（经度,纬度）");
        }
        if (areaMu <= 0 || areaMu > 100000) {
            throw new IllegalArgumentException("面积(亩)需大于 0 且不超过 100000");
        }
        double sideMeters = Math.sqrt(areaMu * 666.6666667);
        double half = sideMeters / 2.0;
        double dLat = half / 111320.0;
        double dLon = half / (111320.0 * Math.max(0.1, Math.cos(Math.toRadians(lat))));
        if (lon - dLon < -180 || lon + dLon > 180 || lat - dLat < -90 || lat + dLat > 90) {
            throw new IllegalArgumentException("中心点加面积生成的边界超出经纬度范围");
        }
        Coordinate[] coords = new Coordinate[]{
                new Coordinate(lon - dLon, lat - dLat),
                new Coordinate(lon + dLon, lat - dLat),
                new Coordinate(lon + dLon, lat + dLat),
                new Coordinate(lon - dLon, lat + dLat),
                new Coordinate(lon - dLon, lat - dLat)
        };
        Polygon polygon = factory.createPolygon(coords);
        if (!new IsValidOp(polygon).isValid() || polygon.getArea() <= 0) {
            throw new IllegalArgumentException("中心点加面积生成的几何无效，请检查经纬度/面积");
        }
        return polygon;
    }

    private String normalize(String text) {
        if (text == null) return "";
        return text.replace("（", "(").replace("）", ")")
                .replaceAll("\\s+", "")
                .toLowerCase(Locale.ROOT);
    }
}
