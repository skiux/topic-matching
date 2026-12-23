package com.topicmatching.person;

import lombok.Getter;
import lombok.Setter;

/** What students and teachers have in common. */
@Getter
@Setter
public abstract class Person {

    private Long id;
    private Long userId;
    /** The student or staff number, which is also the user name of the account. */
    private String number;
    private String name;
}
