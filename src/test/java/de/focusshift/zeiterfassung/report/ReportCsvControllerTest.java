package de.focusshift.zeiterfassung.report;

import de.focusshift.zeiterfassung.ControllerTest;
import de.focusshift.zeiterfassung.usermanagement.UserLocalId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.PrintWriter;
import java.time.Year;
import java.util.Locale;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

@ExtendWith(MockitoExtension.class)
class ReportCsvControllerTest implements ControllerTest {

    private ReportCsvController sut;

    @Mock
    private ReportCsvService reportCsvService;

    @Mock
    private MessageSource messageSource;

    @BeforeEach
    void setUp() {
        sut = new ReportCsvController(reportCsvService, messageSource);
    }

    @Test
    void ensureWeekReportCsvStartsWithByteOrderMark() throws Exception {

        when(messageSource.getMessage(eq("report.weekly.csv.filename"), any(), any(Locale.class))).thenReturn("report.csv");

        doAnswer(invocation -> {
            invocation.<PrintWriter>getArgument(4).println("csv content");
            return null;
        }).when(reportCsvService).writeWeekReportCsv(eq(Year.of(2021)), eq(1), any(Locale.class), eq(new UserLocalId(1L)), any(PrintWriter.class));

        perform(get("/report/year/2021/week/1").param("csv", "").with(oidcSubject("batman")))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-disposition", "attachment;filename=report.csv"))
            .andExpect(content().string("﻿csv content" + System.lineSeparator()));
    }

    private ResultActions perform(MockHttpServletRequestBuilder builder) throws Exception {
        return standaloneSetup(sut)
            .addFilters(new SecurityContextHolderFilter(new HttpSessionSecurityContextRepository()))
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build()
            .perform(builder);
    }
}
