package com.example.Test.controller;


import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.Test.config.Neo4jConnectionTest;


@RestController
@RequestMapping("/test")
public class Neo4jcontroller {

	private final  Neo4jConnectionTest nctest;

	Neo4jcontroller(Neo4jConnectionTest nctest) {
		this.nctest = nctest;
	}
	@GetMapping
	public String addTestConnection() {
		nctest.testconnection();
		return "Connection made";
	}
}
