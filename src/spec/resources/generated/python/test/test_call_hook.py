from datetime import timedelta
from typing import Optional

import pytest
from petstore_client.api_http_response import ResponseHeaders
from petstore_client.call_hook import (
    CallHook,
    CallInfo,
    CallObserver,
    CallOutcome,
    chain,
)
from petstore_client.clock import SystemClock


class _Log:
    def __init__(self) -> None:
        self.events: list[str] = []
        self.outcomes: list[CallOutcome] = []


class _Hook:
    def __init__(self, name: str, log: _Log, observe: bool = True) -> None:
        self._name = name
        self._log = log
        self._observe = observe

    def start(self, info: CallInfo, headers: dict[str, str]) -> Optional[CallObserver]:
        self._log.events.append(f"start {self._name}")
        return _Observer(self._name, self._log) if self._observe else None


class _Observer:
    def __init__(self, name: str, log: _Log) -> None:
        self._name = name
        self._log = log

    def finish(self, outcome: CallOutcome) -> None:
        self._log.events.append(f"finish {self._name}")
        self._log.outcomes.append(outcome)


_INFO = CallInfo(
    operation_id="getItem",
    method="GET",
    url_template="/items/{id}",
    url="https://example.test/items/7",
    server_address="example.test",
    clock=SystemClock(),
)


class TestChain:
    @pytest.mark.bhv("hooks020")
    def test_chained_hooks_start_in_order_finish_their_observers_in_reverse_and_skip_a_no_op_hook(
        self,
    ) -> None:
        log = _Log()
        hook = chain(_Hook("a", log), _Hook("b", log), _Hook("c", log))

        observer = hook.start(_INFO, {})
        assert observer is not None
        observer.finish(
            CallOutcome(
                status_code=200,
                headers=ResponseHeaders(),
                error=None,
                duration=timedelta(),
            )
        )

        assert log.events == [
            "start a",
            "start b",
            "start c",
            "finish c",
            "finish b",
            "finish a",
        ]

    @pytest.mark.bhv("hooks025")
    def test_a_later_hook_that_refuses_the_call_finishes_the_observers_already_started_and_the_caller_gets_its_error(
        self,
    ) -> None:
        log = _Log()
        refusal = RuntimeError("refused")

        class Refusing:
            def start(
                self, info: CallInfo, headers: dict[str, str]
            ) -> Optional[CallObserver]:
                raise refusal

        hook = chain(_Hook("a", log), _Hook("b", log), Refusing(), _Hook("c", log))
        with pytest.raises(RuntimeError) as caught:
            hook.start(_INFO, {})

        assert caught.value is refusal
        assert log.events == ["start a", "start b", "finish b", "finish a"]
        assert (
            log.outcomes
            == [
                CallOutcome(
                    status_code=0, headers=None, error=refusal, duration=timedelta()
                )
            ]
            * 2
        )

    @pytest.mark.bhv("hooks024")
    def test_a_hook_sees_the_headers_as_edited_by_the_hooks_before_it(self) -> None:
        seen: dict[str, str] = {}

        class _Setter:
            def start(
                self, info: CallInfo, headers: dict[str, str]
            ) -> Optional[CallObserver]:
                headers["X-First"] = "1"
                return None

        class _Reader:
            def start(
                self, info: CallInfo, headers: dict[str, str]
            ) -> Optional[CallObserver]:
                seen.update(headers)
                return None

        chain(_Setter(), _Reader()).start(_INFO, {})

        assert seen == {"X-First": "1"}

    @pytest.mark.bhv("langpython203")
    def test_a_hook_that_returns_nothing_is_skipped_when_finishing(self) -> None:
        log = _Log()
        hook = chain(
            _Hook("a", log), _Hook("quiet", log, observe=False), _Hook("c", log)
        )

        observer = hook.start(_INFO, {})
        assert observer is not None
        observer.finish(
            CallOutcome(
                status_code=200,
                headers=ResponseHeaders(),
                error=None,
                duration=timedelta(),
            )
        )

        assert log.events == [
            "start a",
            "start quiet",
            "start c",
            "finish c",
            "finish a",
        ]

    @pytest.mark.bhv("langpython040")
    def test_a_chain_of_no_hooks_does_nothing(self) -> None:
        observer = chain().start(_INFO, {})

        assert observer is not None
        observer.finish(
            CallOutcome(status_code=0, headers=None, error=None, duration=timedelta())
        )

    @pytest.mark.bhv("langpython041")
    def test_a_chain_is_a_call_hook(self) -> None:
        assert isinstance(chain(), CallHook)

    @pytest.mark.bhv("langpython042")
    def test_one_failing_observer_does_not_stop_the_others(self) -> None:
        log = _Log()

        class _Broken:
            def start(
                self, info: CallInfo, headers: dict[str, str]
            ) -> Optional[CallObserver]:
                return self

            def finish(self, outcome: CallOutcome) -> None:
                raise RuntimeError("observer broke")

        observer = chain(_Hook("a", log), _Broken()).start(_INFO, {})
        assert observer is not None
        observer.finish(
            CallOutcome(
                status_code=200,
                headers=ResponseHeaders(),
                error=None,
                duration=timedelta(),
            )
        )

        assert log.events == ["start a", "finish a"]


class TestCallOutcome:
    @pytest.mark.bhv("langpython043")
    def test_the_response_headers_are_a_response_headers_container_read_by_lower_cased_name(
        self,
    ) -> None:
        outcome = CallOutcome(
            status_code=200,
            headers=ResponseHeaders({"X-Mixed": "v"}),
            error=None,
            duration=timedelta(),
        )

        assert outcome.headers is not None
        assert outcome.headers.get("x-mixed") == "v"
        assert isinstance(outcome.headers, ResponseHeaders)

    @pytest.mark.bhv("langpython044")
    def test_no_response_means_no_headers_rather_than_an_empty_map(self) -> None:
        assert (
            CallOutcome(
                status_code=0, headers=None, error=None, duration=timedelta()
            ).headers
            is None
        )
