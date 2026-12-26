import logging
from dataclasses import replace
from datetime import timedelta
from typing import Optional

import pytest
from petstore_client.api_http_response import ResponseHeaders
from petstore_client.call_hook import (
    CallHook,
    CallInfo,
    CallObserver,
    CallOutcome,
    RetryInfo,
    RetryObserver,
    chain,
)
from petstore_client.clock import SystemClock
from petstore_client.logging_call_hook import LoggingCallHook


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
    tags=("items",),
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


class _RecordingHandler(logging.Handler):
    def __init__(self) -> None:
        super().__init__(level=1)
        self.records: list[logging.LogRecord] = []

    def emit(self, record: logging.LogRecord) -> None:
        self.records.append(record)


def _recording_logger(level: int) -> tuple[logging.Logger, _RecordingHandler]:
    logger = logging.Logger("recording", level)
    handler = _RecordingHandler()
    logger.addHandler(handler)
    return logger, handler


def _logged(level: int) -> list[logging.LogRecord]:
    """The records of the logging hook around a failed call with a query string, a credential and a cookie."""
    logger, handler = _recording_logger(level)
    headers = {
        "Authorization": "Bearer hidden-value",
        "traceparent": "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01",
    }
    info = replace(_INFO, url="https://example.test/items/7?key=hidden-value")
    observer = LoggingCallHook(logger).start(info, headers)
    assert observer is not None
    response = ResponseHeaders(
        {
            "Content-Type": "application/json; charset=utf-8",
            "Content-Length": "12",
            "X-Request-Id": "req-1",
            "Set-Cookie": "session=hidden-value",
        }
    )
    observer.finish(
        CallOutcome(
            404, response, RuntimeError("hidden-value"), timedelta(milliseconds=250), 9
        )
    )
    return handler.records


class TestLoggingCallHook:
    @pytest.mark.bhv("logging001")
    def test_the_logging_hook_writes_one_debug_record_with_the_agreed_fields(
        self,
    ) -> None:
        records = _logged(logging.DEBUG)

        assert [record.levelno for record in records] == [logging.DEBUG]
        fields = [
            name for name in vars(records[0]) if "." in name or name == "trace_id"
        ]
        assert (
            ",".join(fields)
            == "operation.name,operation.tags,http.request.method,server.address,url.template,http.response.status_code,http.client.request.duration,http.request.attempts,http.request.body.size,http.response.body.size,http.response.content_type,error.type,http.response.request_id,trace_id"
        )

    @pytest.mark.bhv("logging002")
    def test_no_record_of_the_logging_hook_holds_a_query_string_a_header_value_or_a_credential(
        self,
    ) -> None:
        assert "hidden-value" not in "".join(
            f"{record.getMessage()} {vars(record)}" for record in _logged(1)
        )

    @pytest.mark.bhv("logging003")
    def test_the_logging_hook_writes_one_warning_record_for_a_retry(self) -> None:
        logger, handler = _recording_logger(logging.DEBUG)
        observer = LoggingCallHook(logger).start(_INFO, {})
        assert isinstance(observer, RetryObserver)

        observer.retry(RetryInfo(1, timedelta(milliseconds=500), 429, None))

        fields = vars(handler.records[0])
        assert handler.records[0].levelno == logging.WARNING
        assert [
            fields["retry.reason"],
            fields["retry.attempt"],
            fields["retry.delay"],
        ] == [
            "rate_limit",
            1,
            0.5,
        ]
