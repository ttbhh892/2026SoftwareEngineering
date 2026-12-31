package com.campus.animal.animal.web;

import com.campus.animal.animal.api.AreaQuery;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/activity-areas")
public class ActivityAreaController {
    private final AreaQuery areas;
    public ActivityAreaController(AreaQuery areas) { this.areas = areas; }

    @GetMapping
    public List<AreaQuery.Area> list() { return areas.listPublic(); }
}
