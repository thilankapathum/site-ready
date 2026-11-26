package dev.thilanka.site_ready.service;


import dev.thilanka.site_ready.entity.Report;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ExportService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private static final String[] HEADERS = {
            "Site ID", "Project", "RAT", "Version", "Status", "Responsibility",
            "Assigned Engineer", "Uploader", "Vendor", "Created At", "Last Updated", "Naming Key"
    };
    // PAC columns only for ADMIN / MANAGER / VENDOR_MANAGER exports
    private static final String[] HEADERS_WITH_PAC = java.util.stream.Stream
            .concat(java.util.Arrays.stream(HEADERS), java.util.stream.Stream.of("PAC Issued", "PAC Issued At"))
            .toArray(String[]::new);

    public byte[] exportExcel(List<Report> reports, boolean includePac) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("SSV Reports");
            sheet.setDefaultColumnWidth(20);

            // Header style
            CellStyle headerStyle = wb.createCellStyle();
            Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);

            // Title row
            Row titleRow = sheet.createRow(0);
            Cell titleCell = titleRow.createCell(0);
            titleCell.setCellValue("SSV Document Management System — Report Export");
            CellStyle titleStyle = wb.createCellStyle();
            Font titleFont = wb.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            titleStyle.setFont(titleFont);
            titleCell.setCellStyle(titleStyle);
            sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 9));

            // Column headers
            String[] headers = includePac ? HEADERS_WITH_PAC : HEADERS;
            Row headerRow = sheet.createRow(2);
            for (int i = 0; i < headers.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(headers[i]);
                cell.setCellStyle(headerStyle);
            }

            // Data rows
            int rowIdx = 3;
            CellStyle altStyle = wb.createCellStyle();
            altStyle.setFillForegroundColor(IndexedColors.LIGHT_CORNFLOWER_BLUE.getIndex());
            altStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            for (Report r : reports) {
                Row row = sheet.createRow(rowIdx++);
                if (rowIdx % 2 == 0) {
                    for (int c = 0; c < headers.length; c++) row.createCell(c).setCellStyle(altStyle);
                }
                setCellValue(row, 0, r.getSiteId());
                setCellValue(row, 1, r.getProject());
                setCellValue(row, 2, r.getRat());
                setCellValue(row, 3, "V" + r.getCurrentVersion());
                setCellValue(row, 4, r.getCurrentStatus().name());
                setCellValue(row, 5, r.getCurrentResponsibility().name());
                setCellValue(row, 6, r.getAssignedEngineer() != null ? r.getAssignedEngineer().getFullName() : "Unassigned");
                setCellValue(row, 7, r.getCreatedByVendor().getFullName());
                setCellValue(row, 8, r.getCreatedByVendor().getCompany().getName());
                setCellValue(row, 9, r.getCreatedAt() != null ? r.getCreatedAt().format(FMT) : "");
                setCellValue(row, 10, r.getUpdatedAt() != null ? r.getUpdatedAt().format(FMT) : "");
                setCellValue(row, 11, r.getNamingKey());
                if (includePac) {
                    setCellValue(row, 12, r.isPacIssued() ? "Yes" : "No");
                    setCellValue(row, 13, r.getPacIssuedAt() != null ? r.getPacIssuedAt().format(FMT) : "");
                }
            }

            // Auto-size columns
            for (int i = 0; i < headers.length; i++) sheet.autoSizeColumn(i);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    public byte[] exportCsv(List<Report> reports, boolean includePac) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.join(",", includePac ? HEADERS_WITH_PAC : HEADERS)).append("\n");
        for (Report r : reports) {
            sb.append(csv(r.getSiteId())).append(",")
                    .append(csv(r.getProject())).append(",")
                    .append(csv(r.getRat())).append(",")
                    .append("V").append(r.getCurrentVersion()).append(",")
                    .append(r.getCurrentStatus()).append(",")
                    .append(r.getCurrentResponsibility()).append(",")
                    .append(csv(r.getAssignedEngineer() != null ? r.getAssignedEngineer().getFullName() : "Unassigned")).append(",")
                    .append(csv(r.getCreatedByVendor().getFullName())).append(",")
                    .append(csv(r.getVendorCompany().getName())).append(",")
                    .append(r.getCreatedAt() != null ? r.getCreatedAt().format(FMT) : "").append(",")
                    .append(r.getUpdatedAt() != null ? r.getUpdatedAt().format(FMT) : "").append(",")
                    .append(csv(r.getNamingKey()));
            if (includePac) {
                sb.append(",").append(r.isPacIssued() ? "Yes" : "No")
                        .append(",").append(r.getPacIssuedAt() != null ? r.getPacIssuedAt().format(FMT) : "");
            }
            sb.append("\n");
        }
        return sb.toString().getBytes();
    }

    private void setCellValue(Row row, int col, String value) {
        Cell cell = row.getCell(col);
        if (cell == null) cell = row.createCell(col);
        cell.setCellValue(value != null ? value : "");
    }

    private String csv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
