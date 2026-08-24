package com.example.Test.config;

import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.springframework.stereotype.Component;

@Component
public class Neo4jConnectionTest {
	private final Driver driver;


	Neo4jConnectionTest(Driver driver) {
		this.driver = driver;
	}
	public void testconnection() {
		
		try(Session session = driver.session()){
			session.run("Return 1");
		}
	
	
}
}
