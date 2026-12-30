package com.agri.cms.system.service.impl;

import com.agri.cms.system.domain.vo.ReportVO.FilterOption;
import com.agri.cms.system.domain.vo.ReportVO.FilterOptions;
import com.agri.cms.system.mapper.ReportOperatorMapper;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/** 报表选项只取当前日期和权限范围内的记录。机手的电话号码仅用于服务端关联。 */
@Component
final class ReportFilterCatalog {
    record Operator(String accountId, String phone, String label) { }
    record Catalog(FilterOptions options, Map<String, Operator> bySelection, Map<String, String> labelsByPhone) { }

    private final ReportOperatorMapper directory;
    private final SecretKeySpec key;

    ReportFilterCatalog(ReportOperatorMapper directory) {
        this.directory = directory;
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        key = new SecretKeySpec(secret, "HmacSHA256");
    }

    Catalog build(List<Map<String, Object>> rows) {
        Map<String, String> districts = new LinkedHashMap<>();
        Map<String, String> types = new LinkedHashMap<>();
        var ids = new TreeSet<String>();
        var phones = new TreeSet<String>();
        for (var row : rows) {
            if (!text(row, "district_key").isEmpty()) districts.put(text(row, "district_key"), text(row, "district"));
            if (!text(row, "work_key").isEmpty()) types.put(text(row, "work_key"), text(row, "work_name"));
            String id = text(row, "assignee_id");
            String phone = text(row, "phone_number");
            if (id.matches("[1-9][0-9]{0,18}")) ids.add(id);
            if (!phone.isEmpty()) phones.add(phone);
        }

        Map<String, Operator> directoryById = new HashMap<>();
        Map<String, Operator> directoryByPhone = new HashMap<>();
        List<String> idList = List.copyOf(ids);
        List<String> phoneList = List.copyOf(phones);
        for (int offset = 0; offset < Math.max(idList.size(), phoneList.size()); offset += 250) {
            List<String> idBatch = batch(idList, offset);
            List<String> phoneBatch = batch(phoneList, offset);
            for (var row : directory.resolve(idBatch, phoneBatch)) {
                String id = text(row, "account_id");
                String phone = text(row, "phone_number");
                boolean unique = !phone.isEmpty() && row.get("phone_matches") instanceof Number n && n.intValue() == 1;
                String nick = text(row, "nick_name");
                if (nick.matches("[+\\s0-9-]{5,}")) nick = "";
                var operator = new Operator(id, unique ? phone : null, nick);
                directoryById.put(id, operator);
                if (unique) directoryByPhone.put(phone, operator);
            }
        }

        Map<String, Operator> visible = new LinkedHashMap<>();
        for (String id : ids) {
            visible.put("account:" + id, directoryById.getOrDefault(id, new Operator(id, null, "")));
        }
        for (String phone : phones) {
            Operator operator = directoryByPhone.get(phone);
            if (operator != null) visible.putIfAbsent("account:" + operator.accountId(), operator);
            else visible.put("line:" + phone, new Operator(null, phone, ""));
        }

        Map<String, Operator> bySelection = new LinkedHashMap<>();
        Map<String, String> labelsByPhone = new HashMap<>();
        List<FilterOption> options = new ArrayList<>();
        int index = 0;
        for (var entry : visible.entrySet()) {
            Operator operator = entry.getValue();
            index++;
            String label = operator.label().isEmpty() ? "机手 " + index : operator.label();
            String choice = token(entry.getKey());
            options.add(new FilterOption(choice, label));
            bySelection.put(choice, operator);
            if (operator.phone() != null) labelsByPhone.put(operator.phone(), label);
        }
        return new Catalog(new FilterOptions(options(districts), options(types), List.copyOf(options)),
                Map.copyOf(bySelection), Map.copyOf(labelsByPhone));
    }

    private String token(String identifier) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(identifier.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Cannot encode report filter", error);
        }
    }

    private static List<String> batch(List<String> values, int offset) {
        return offset >= values.size() ? List.of() : values.subList(offset, Math.min(values.size(), offset + 250));
    }

    private static List<FilterOption> options(Map<String, String> values) {
        return values.entrySet().stream().map(entry -> new FilterOption(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparing(FilterOption::label).thenComparing(FilterOption::value)).toList();
    }

    private static String text(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value == null ? "" : value.toString().trim();
    }
}
