package com.companyz.ems.dao;

import com.companyz.ems.model.LookupItem;
import java.util.List;

/**
 * Reads the shared lookup tables for the edit and add forms (PT-4, PT-9): job titles, divisions,
 * states and cities. Each list is sorted by name for the form's dropdowns.
 */
public interface LookupDao {

    /** Every row of {@code job_titles}, as job_titleID and job_title. */
    List<LookupItem> jobTitles();

    /** Every row of {@code division}, as divID and Name. */
    List<LookupItem> divisions();

    /** Every row of {@code states}, as stateID and the two-letter abbreviation. */
    List<LookupItem> states();

    /** Every row of {@code cities}, as cityID and city_name. */
    List<LookupItem> cities();
}
