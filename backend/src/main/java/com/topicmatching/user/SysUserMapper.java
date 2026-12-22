package com.topicmatching.user;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.topicmatching.common.web.PageQuery;

@Mapper
interface SysUserMapper {

    SysUser selectById(long id);

    SysUser selectByUsername(String username);

    /** Locks the accounts in the order of their ids. */
    List<SysUser> selectForUpdate(@Param("ids") List<Long> ids);

    List<SysUser> selectPage(@Param("query") UserQuery query, @Param("page") PageQuery page);

    long count(@Param("query") UserQuery query);

    int countByRole(Role role);

    /** Inserts the account and sets its generated id. */
    int insert(SysUser user);

    /** Updates everything that can change: password, enabled and by whom it was disabled. */
    int update(SysUser user);
}
