package com.aifitness.auth;
import jakarta.persistence.*;
import java.util.UUID;
@Entity @Table(name="users") public class User {
 @Id @GeneratedValue(strategy=GenerationType.UUID) public UUID id;
 @Column(nullable=false,unique=true) public String email;
 @Column(name="password_hash",nullable=false) public String passwordHash;
 protected User(){}
 public User(String email,String passwordHash){this.email=email;this.passwordHash=passwordHash;}
}
