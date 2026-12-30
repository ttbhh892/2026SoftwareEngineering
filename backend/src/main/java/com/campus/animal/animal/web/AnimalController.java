package com.campus.animal.animal.web;

import com.campus.animal.animal.application.*;
import com.campus.animal.animal.domain.AnimalStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/animals")
public class AnimalController {
    private final AnimalPublicQuery query;
    public AnimalController(AnimalPublicQuery query) { this.query = query; }
    @GetMapping
    public AnimalPage<PublicAnimal> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) AnimalStatus status) {
        return query.list(PageQuery.of(page, size, sort), status);
    }
    @GetMapping("/{id}")
    public PublicAnimal get(@PathVariable long id) { return query.get(id); }
}
