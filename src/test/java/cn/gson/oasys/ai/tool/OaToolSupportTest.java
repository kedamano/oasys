package cn.gson.oasys.ai.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Date;

import org.junit.jupiter.api.Test;

class OaToolSupportTest {

    @Test
    void parsesAndFormatsDateTime() {
        Date date = OaToolSupport.parseDateTime("2026-12-26 09:00", false);
        assertEquals("2026-12-26 09:00", OaToolSupport.formatDateTime(date));
    }

    @Test
    void dateOnlyUsesStartOrEndOfDay() {
        Date start = OaToolSupport.parseDateTime("2026-12-26", false);
        Date end = OaToolSupport.parseDateTime("2026-12-26", true);
        assertEquals("2026-12-26 00:00", OaToolSupport.formatDateTime(start));
        assertEquals("2026-12-26 23:59", OaToolSupport.formatDateTime(end));
        assertTrue(end.after(start));
    }

    @Test
    void rejectsInvalidFormat() {
        assertThrows(IllegalArgumentException.class, () -> OaToolSupport.parseDateTime("明天上午", false));
    }

    @Test
    void buildsSchemaWithRequiredFields() {
        var schema = OaToolSupport.schema("title", "!string", "limit", "integer");
        assertEquals("object", schema.getString("type"));
        assertEquals(1, schema.getJSONArray("required").size());
        assertEquals("title", schema.getJSONArray("required").getString(0));
        assertEquals("string", schema.getJSONObject("properties").getJSONObject("title").getString("type"));
        assertEquals("integer", schema.getJSONObject("properties").getJSONObject("limit").getString("type"));
    }
}
