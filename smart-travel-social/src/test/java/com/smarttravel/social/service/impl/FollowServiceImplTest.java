package com.smarttravel.social.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarttravel.common.dto.Result;
import com.smarttravel.common.dto.UserDTO;
import com.smarttravel.common.utils.UserHolder;
import com.smarttravel.social.entity.Follow;
import com.smarttravel.social.mapper.FollowMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FollowServiceImplTest {
    @Mock private FollowMapper mapper;
    @Mock private StringRedisTemplate redis;
    @Mock private SetOperations<String, String> sets;
    @Captor private ArgumentCaptor<Wrapper<Follow>> deletion;
    private final FollowServiceImpl service = new FollowServiceImpl();

    @BeforeEach
    void signIn() {
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "stringRedisTemplate", redis);
        UserHolder.setUser(UserDTO.builder().id(12L).build());
        when(redis.opsForSet()).thenReturn(sets);
    }

    @AfterEach
    void clearCurrentUser() {
        UserHolder.removeUser();
    }

    @Test
    void followPersistsTheDirectedPairAndUpdatesTheCurrentUsersSet() {
        Result result = service.follow(34L, true);

        assertThat(result.getSuccess()).isTrue();
        ArgumentCaptor<Follow> row = ArgumentCaptor.forClass(Follow.class);
        verify(mapper).insert(row.capture());
        assertThat(row.getValue().getUserId()).isEqualTo(12L);
        assertThat(row.getValue().getFollowUserId()).isEqualTo(34L);
        verify(sets).add("follow:12", "34");
    }

    @Test
    void unfollowRestrictsDeletionToBothUsersAndRemovesTheCachedId() {
        Result result = service.follow(34L, false);

        assertThat(result.getSuccess()).isTrue();
        verify(mapper).delete(deletion.capture());
        QueryWrapper<?> filter = (QueryWrapper<?>) deletion.getValue();
        assertThat(filter.getSqlSegment()).contains("user_id =", "follow_user_id =", " AND ");
        assertThat(filter.getParamNameValuePairs().values()).containsExactlyInAnyOrder(12L, 34L);
        verify(sets).remove("follow:12", "34");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = {true, false})
    void onlyAnExplicitMembershipHitCountsAsFollowing(Boolean member) {
        when(sets.isMember("follow:12", "34")).thenReturn(member);
        assertThat(service.isFollow(34L).getData()).isEqualTo(Boolean.TRUE.equals(member));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void missingOrEmptyIntersectionReturnsAnEmptyList(Set<String> intersection) {
        when(sets.intersect("follow:12", "follow:34")).thenReturn(intersection);
        assertThat(service.getCommonFollow(34L).getData()).isEqualTo(List.of());
    }

    @Test
    void commonFollowReturnsTheIntersectionOfBothUsersSets() {
        Set<String> common = Set.of("56", "78");
        when(sets.intersect("follow:12", "follow:34")).thenReturn(common);
        assertThat(service.getCommonFollow(34L).getData()).isEqualTo(common);
    }
}
