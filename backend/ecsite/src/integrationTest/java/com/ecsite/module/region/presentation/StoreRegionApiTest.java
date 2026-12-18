package com.ecsite.module.region.presentation;

import com.ecsite.support.config.IntegrationTest;
import com.ecsite.support.security.TestTokens;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 店舗 API の地域の操作の受け入れテスト
 *
 * <p>3 つとも token なしで使える。最初のデータの郵便番号を引く。
 */
@IntegrationTest
class StoreRegionApiTest {

    // ============================== Bean ==============================

    /**
     * API を呼ぶ MockMvc
     */
    @Autowired
    MockMvc mockMvc;

    // ============================== テスト ==============================

    @Nested
    @DisplayName("都道府県と市区町村の一覧")
    class Lists {

        @Test
        @DisplayName("AC-250 都道府県の一覧を、token なしで、コードの順に返す")
        void prefectures() throws Exception {
            // 操作と確認：47 件で、北海道から沖縄県の順
            mockMvc.perform(get("/api/store/prefectures").with(TestTokens.none()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items", hasSize(47)))
                    .andExpect(jsonPath("$.items[0].code").value("01"))
                    .andExpect(jsonPath("$.items[0].name").value("北海道"))
                    .andExpect(jsonPath("$.items[46].code").value("47"));
        }

        @Test
        @DisplayName("AC-250 都道府県の市区町村の一覧を、token なしで返す")
        void municipalities() throws Exception {
            // 操作と確認：東京都の最初は千代田区
            mockMvc.perform(get("/api/store/prefectures/13/municipalities").with(TestTokens.none()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[0].code").value("13101"))
                    .andExpect(jsonPath("$.items[0].name").value("千代田区"));
        }

        @Test
        @DisplayName("ない都道府県の市区町村の一覧は 404")
        void unknownPrefecture() throws Exception {
            // 操作と確認：見つからない
            mockMvc.perform(get("/api/store/prefectures/48/municipalities").with(TestTokens.none()))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
        }

        @ParameterizedTest(name = "「{0}」")
        @ValueSource(strings = {"1", "123", "ab"})
        @DisplayName("2 桁の数字の 1 つ外（1 桁・3 桁・英字）の都道府県コードは 400")
        void invalidPrefectureCode(String code) throws Exception {
            // 操作と確認：形式の誤りとして拒否する
            mockMvc.perform(get("/api/store/prefectures/" + code + "/municipalities").with(TestTokens.none()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
        }
    }

    @Nested
    @DisplayName("郵便番号の検索")
    class PostalCodes {

        @Test
        @DisplayName("AC-253 郵便番号で引くと、都道府県・市区町村・町域を、token なしで返す")
        void postalCode() throws Exception {
            // 操作と確認：100-0001 は、東京都千代田区千代田の 1 件
            mockMvc.perform(get("/api/store/postal-codes/1000001").with(TestTokens.none()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items", hasSize(1)))
                    .andExpect(jsonPath("$.items[0].prefecture.code").value("13"))
                    .andExpect(jsonPath("$.items[0].prefecture.name").value("東京都"))
                    .andExpect(jsonPath("$.items[0].municipality.code").value("13101"))
                    .andExpect(jsonPath("$.items[0].municipality.name").value("千代田区"))
                    .andExpect(jsonPath("$.items[0].townName").value("千代田"));
        }

        @Test
        @DisplayName("AC-254 1 つの郵便番号に複数の住所があれば、全てを並び順に返す")
        void multipleAddresses() throws Exception {
            // 操作と確認：069-1334 は、同じ市区町村の 2 つの町域
            mockMvc.perform(get("/api/store/postal-codes/0691334").with(TestTokens.none()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items", hasSize(2)))
                    .andExpect(jsonPath("$.items[*].municipality.code", everyItem(is("01428"))))
                    .andExpect(jsonPath("$.items[*].townName", contains("錦町北", "錦町南")));
        }

        @Test
        @DisplayName("AC-254 1 つの郵便番号が 2 つの市区町村にまたがるときも、全てを並び順に返す")
        void addressesAcrossMunicipalities() throws Exception {
            // 操作と確認：004-0000 は、札幌市の 2 つの区
            mockMvc.perform(get("/api/store/postal-codes/0040000").with(TestTokens.none()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items[*].municipality.name", contains("札幌市厚別区", "札幌市清田区")));
        }

        @Test
        @DisplayName("AC-283 町域名が注記だけの郵便番号は、町域を空にし、都道府県と市区町村だけを返す")
        void noteOnlyTownName() throws Exception {
            // 操作と確認：060-0000 は、北海道札幌市中央区で、町域は空
            mockMvc.perform(get("/api/store/postal-codes/0600000").with(TestTokens.none()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items", hasSize(1)))
                    .andExpect(jsonPath("$.items[0].townName").value(""))
                    .andExpect(jsonPath("$.items[0].prefecture.code").value("01"))
                    .andExpect(jsonPath("$.items[0].municipality.name").value("札幌市中央区"));
        }

        @Test
        @DisplayName("AC-256 ない郵便番号は、200 で空の一覧を返す")
        void unknownPostalCode() throws Exception {
            // 操作と確認：拒否せず、空の一覧
            mockMvc.perform(get("/api/store/postal-codes/9999999").with(TestTokens.none()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items", hasSize(0)));
        }

        @Test
        @DisplayName("形の正しくない郵便番号は 400")
        void invalidPostalCode() throws Exception {
            // 操作と確認：ハイフンを含む郵便番号は、入力の誤り
            mockMvc.perform(get("/api/store/postal-codes/100-0001").with(TestTokens.none()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
        }

        @ParameterizedTest(name = "「{0}」")
        @ValueSource(strings = {"100000", "10000012", "100000a"})
        @DisplayName("7 桁の数字の 1 つ外（6 桁・8 桁・英字）の郵便番号は 400")
        void postalCodeOffByOne(String postalCode) throws Exception {
            // 操作と確認：形式の誤りとして拒否する
            mockMvc.perform(get("/api/store/postal-codes/" + postalCode).with(TestTokens.none()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
        }
    }
}
