package com.companyz.ems.dao.jdbc;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The search query also returns the job title and division keys, so the edit form can preselect them. */
class JdbcEmployeeDaoLookupIdsTest {

    @Test
    void selectReturnsJobTitleAndDivisionIds() {
        String sql = JdbcEmployeeDao.SELECT_EMPLOYEES;
        assertTrue(sql.contains("ejt.job_titleID"));
        assertTrue(sql.contains("ed.divID"));
    }
}
