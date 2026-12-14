*** Settings ***

*** Test Cases ***
Z1 First Test Starts Mutual Recursion
    Ping    6
    Log    done

Z2 Second Test Starts Mutual Recursion
    Pong    6
    Log    done

Z3 Control Calls One Way
    Down One    6
    Log    done

*** Keywords ***
Ping
    [Arguments]    ${n}
    IF    ${n} > 0
        Pong    ${n - 1}
    END

Pong
    [Arguments]    ${n}
    IF    ${n} > 0
        Ping    ${n - 1}
    END

Down One
    [Arguments]    ${n}
    IF    ${n} > 0
        Down Two    ${n - 1}
    END

Down Two
    [Arguments]    ${n}
    Log    ${n}
