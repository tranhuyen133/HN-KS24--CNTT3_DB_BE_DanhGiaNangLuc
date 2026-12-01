package vn.rikkei.cinemabox;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class CustomerAndShowtimeIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void showtimesPhimKhongTonTai_tra404() throws Exception {
        mvc.perform(get("/api/movies/9999/showtimes"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void taoKhachHang_saiValidationVaTrungEmail() throws Exception {
        String email = "khach-" + UUID.randomUUID() + "@example.com";

        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName": "Nguyễn A", "email": "%s", "phone": "0123456789", "memberLevel": "VIP"}
                                """.formatted(email)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        String validBody = """
                {"fullName": "Nguyễn A", "email": "%s", "phone": "0901234567"}
                """.formatted(email);

        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberLevel").value("STANDARD"));

        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("CONFLICT"));
    }

    @Test
    void danhSachKhachHang_thamSoSaiTra400() throws Exception {
        mvc.perform(get("/api/customers?page=-1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/customers?size=26")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/customers?page=abc")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/customers?memberLevel=VIP")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/customers/abc")).andExpect(status().isBadRequest());
    }
}
