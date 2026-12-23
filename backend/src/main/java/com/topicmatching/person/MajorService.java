package com.topicmatching.person;

import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.topicmatching.common.error.BusinessException;
import com.topicmatching.common.error.ErrorCode;
import com.topicmatching.common.error.ErrorItem;
import com.topicmatching.common.transaction.WriteTransaction;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class MajorService {

    private final MajorMapper majorMapper;

    @Transactional(readOnly = true)
    public List<Major> list() {
        return majorMapper.selectAll();
    }

    @Transactional(readOnly = true)
    public Major get(long id) {
        Major major = majorMapper.selectById(id);
        if (major == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "专业不存在");
        }
        return major;
    }

    @WriteTransaction
    public Major save(String name) {
        Major major = new Major();
        major.setName(name);
        try {
            majorMapper.insert(major);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "专业已存在",
                    List.of(new ErrorItem("name", "与已有专业重复")));
        }
        return major;
    }
}
