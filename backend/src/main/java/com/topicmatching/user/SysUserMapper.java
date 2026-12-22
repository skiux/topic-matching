package com.topicmatching.user;

import org.apache.ibatis.annotations.Mapper;

@Mapper
interface SysUserMapper {

    SysUser selectByUsername(String username);

    int countByRole(Role role);

    /** Inserts the account and sets its generated id. */
    int insert(SysUser user);
}
