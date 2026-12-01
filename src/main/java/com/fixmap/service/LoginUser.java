package com.fixmap.service;

/** 로그인한 사람. type은 DataGSM의 objectType(STUDENT, TEACHER)이고, administration은 행정실 선생님인지다. 역할은 LoginService.roleOf로 정한다. */
public record LoginUser(long id, String email, String name, String type, boolean administration) {
}
