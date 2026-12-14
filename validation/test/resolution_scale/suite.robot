*** Settings ***
Library          stub_lib.py

*** Test Cases ***
D01 1 Runtime Branches Before Known Name
    ${name}    Set Variable    Step Red
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END
    Run Keyword    ${name}

D02 2 Runtime Branches Before Known Name
    ${name}    Set Variable    Step Red
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END
    ${f2}    Stub Flag
    IF    ${f2}
        ${v2}    Set Variable    a2
    ELSE
        ${v2}    Set Variable    b2
    END
    Run Keyword    ${name}

D03 3 Runtime Branches Before Known Name
    ${name}    Set Variable    Step Red
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END
    ${f2}    Stub Flag
    IF    ${f2}
        ${v2}    Set Variable    a2
    ELSE
        ${v2}    Set Variable    b2
    END
    ${f3}    Stub Flag
    IF    ${f3}
        ${v3}    Set Variable    a3
    ELSE
        ${v3}    Set Variable    b3
    END
    Run Keyword    ${name}

D04 4 Runtime Branches Before Known Name
    ${name}    Set Variable    Step Red
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END
    ${f2}    Stub Flag
    IF    ${f2}
        ${v2}    Set Variable    a2
    ELSE
        ${v2}    Set Variable    b2
    END
    ${f3}    Stub Flag
    IF    ${f3}
        ${v3}    Set Variable    a3
    ELSE
        ${v3}    Set Variable    b3
    END
    ${f4}    Stub Flag
    IF    ${f4}
        ${v4}    Set Variable    a4
    ELSE
        ${v4}    Set Variable    b4
    END
    Run Keyword    ${name}

D05 5 Runtime Branches Before Known Name
    ${name}    Set Variable    Step Red
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END
    ${f2}    Stub Flag
    IF    ${f2}
        ${v2}    Set Variable    a2
    ELSE
        ${v2}    Set Variable    b2
    END
    ${f3}    Stub Flag
    IF    ${f3}
        ${v3}    Set Variable    a3
    ELSE
        ${v3}    Set Variable    b3
    END
    ${f4}    Stub Flag
    IF    ${f4}
        ${v4}    Set Variable    a4
    ELSE
        ${v4}    Set Variable    b4
    END
    ${f5}    Stub Flag
    IF    ${f5}
        ${v5}    Set Variable    a5
    ELSE
        ${v5}    Set Variable    b5
    END
    Run Keyword    ${name}

D06 6 Runtime Branches Before Known Name
    ${name}    Set Variable    Step Red
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END
    ${f2}    Stub Flag
    IF    ${f2}
        ${v2}    Set Variable    a2
    ELSE
        ${v2}    Set Variable    b2
    END
    ${f3}    Stub Flag
    IF    ${f3}
        ${v3}    Set Variable    a3
    ELSE
        ${v3}    Set Variable    b3
    END
    ${f4}    Stub Flag
    IF    ${f4}
        ${v4}    Set Variable    a4
    ELSE
        ${v4}    Set Variable    b4
    END
    ${f5}    Stub Flag
    IF    ${f5}
        ${v5}    Set Variable    a5
    ELSE
        ${v5}    Set Variable    b5
    END
    ${f6}    Stub Flag
    IF    ${f6}
        ${v6}    Set Variable    a6
    ELSE
        ${v6}    Set Variable    b6
    END
    Run Keyword    ${name}

D08 8 Runtime Branches Before Known Name
    ${name}    Set Variable    Step Red
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END
    ${f2}    Stub Flag
    IF    ${f2}
        ${v2}    Set Variable    a2
    ELSE
        ${v2}    Set Variable    b2
    END
    ${f3}    Stub Flag
    IF    ${f3}
        ${v3}    Set Variable    a3
    ELSE
        ${v3}    Set Variable    b3
    END
    ${f4}    Stub Flag
    IF    ${f4}
        ${v4}    Set Variable    a4
    ELSE
        ${v4}    Set Variable    b4
    END
    ${f5}    Stub Flag
    IF    ${f5}
        ${v5}    Set Variable    a5
    ELSE
        ${v5}    Set Variable    b5
    END
    ${f6}    Stub Flag
    IF    ${f6}
        ${v6}    Set Variable    a6
    ELSE
        ${v6}    Set Variable    b6
    END
    ${f7}    Stub Flag
    IF    ${f7}
        ${v7}    Set Variable    a7
    ELSE
        ${v7}    Set Variable    b7
    END
    ${f8}    Stub Flag
    IF    ${f8}
        ${v8}    Set Variable    a8
    ELSE
        ${v8}    Set Variable    b8
    END
    Run Keyword    ${name}

D10 10 Runtime Branches Before Known Name
    ${name}    Set Variable    Step Red
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END
    ${f2}    Stub Flag
    IF    ${f2}
        ${v2}    Set Variable    a2
    ELSE
        ${v2}    Set Variable    b2
    END
    ${f3}    Stub Flag
    IF    ${f3}
        ${v3}    Set Variable    a3
    ELSE
        ${v3}    Set Variable    b3
    END
    ${f4}    Stub Flag
    IF    ${f4}
        ${v4}    Set Variable    a4
    ELSE
        ${v4}    Set Variable    b4
    END
    ${f5}    Stub Flag
    IF    ${f5}
        ${v5}    Set Variable    a5
    ELSE
        ${v5}    Set Variable    b5
    END
    ${f6}    Stub Flag
    IF    ${f6}
        ${v6}    Set Variable    a6
    ELSE
        ${v6}    Set Variable    b6
    END
    ${f7}    Stub Flag
    IF    ${f7}
        ${v7}    Set Variable    a7
    ELSE
        ${v7}    Set Variable    b7
    END
    ${f8}    Stub Flag
    IF    ${f8}
        ${v8}    Set Variable    a8
    ELSE
        ${v8}    Set Variable    b8
    END
    ${f9}    Stub Flag
    IF    ${f9}
        ${v9}    Set Variable    a9
    ELSE
        ${v9}    Set Variable    b9
    END
    ${f10}    Stub Flag
    IF    ${f10}
        ${v10}    Set Variable    a10
    ELSE
        ${v10}    Set Variable    b10
    END
    Run Keyword    ${name}

E01 1 Runtime Branches In Loop Body
    ${names}    Create List    Red
    FOR    ${color}    IN    @{names}
        ${f1}    Stub Flag
        IF    ${f1}
            ${v1}    Set Variable    a1
        ELSE
            ${v1}    Set Variable    b1
        END
        Run Keyword    Step ${color}
    END

E02 2 Runtime Branches In Loop Body
    ${names}    Create List    Red
    FOR    ${color}    IN    @{names}
        ${f1}    Stub Flag
        IF    ${f1}
            ${v1}    Set Variable    a1
        ELSE
            ${v1}    Set Variable    b1
        END
        ${f2}    Stub Flag
        IF    ${f2}
            ${v2}    Set Variable    a2
        ELSE
            ${v2}    Set Variable    b2
        END
        Run Keyword    Step ${color}
    END

E03 3 Runtime Branches In Loop Body
    ${names}    Create List    Red
    FOR    ${color}    IN    @{names}
        ${f1}    Stub Flag
        IF    ${f1}
            ${v1}    Set Variable    a1
        ELSE
            ${v1}    Set Variable    b1
        END
        ${f2}    Stub Flag
        IF    ${f2}
            ${v2}    Set Variable    a2
        ELSE
            ${v2}    Set Variable    b2
        END
        ${f3}    Stub Flag
        IF    ${f3}
            ${v3}    Set Variable    a3
        ELSE
            ${v3}    Set Variable    b3
        END
        Run Keyword    Step ${color}
    END

E04 4 Runtime Branches In Loop Body
    ${names}    Create List    Red
    FOR    ${color}    IN    @{names}
        ${f1}    Stub Flag
        IF    ${f1}
            ${v1}    Set Variable    a1
        ELSE
            ${v1}    Set Variable    b1
        END
        ${f2}    Stub Flag
        IF    ${f2}
            ${v2}    Set Variable    a2
        ELSE
            ${v2}    Set Variable    b2
        END
        ${f3}    Stub Flag
        IF    ${f3}
            ${v3}    Set Variable    a3
        ELSE
            ${v3}    Set Variable    b3
        END
        ${f4}    Stub Flag
        IF    ${f4}
            ${v4}    Set Variable    a4
        ELSE
            ${v4}    Set Variable    b4
        END
        Run Keyword    Step ${color}
    END

E06 6 Runtime Branches In Loop Body
    ${names}    Create List    Red
    FOR    ${color}    IN    @{names}
        ${f1}    Stub Flag
        IF    ${f1}
            ${v1}    Set Variable    a1
        ELSE
            ${v1}    Set Variable    b1
        END
        ${f2}    Stub Flag
        IF    ${f2}
            ${v2}    Set Variable    a2
        ELSE
            ${v2}    Set Variable    b2
        END
        ${f3}    Stub Flag
        IF    ${f3}
            ${v3}    Set Variable    a3
        ELSE
            ${v3}    Set Variable    b3
        END
        ${f4}    Stub Flag
        IF    ${f4}
            ${v4}    Set Variable    a4
        ELSE
            ${v4}    Set Variable    b4
        END
        ${f5}    Stub Flag
        IF    ${f5}
            ${v5}    Set Variable    a5
        ELSE
            ${v5}    Set Variable    b5
        END
        ${f6}    Stub Flag
        IF    ${f6}
            ${v6}    Set Variable    a6
        ELSE
            ${v6}    Set Variable    b6
        END
        Run Keyword    Step ${color}
    END

E08 8 Runtime Branches In Loop Body
    ${names}    Create List    Red
    FOR    ${color}    IN    @{names}
        ${f1}    Stub Flag
        IF    ${f1}
            ${v1}    Set Variable    a1
        ELSE
            ${v1}    Set Variable    b1
        END
        ${f2}    Stub Flag
        IF    ${f2}
            ${v2}    Set Variable    a2
        ELSE
            ${v2}    Set Variable    b2
        END
        ${f3}    Stub Flag
        IF    ${f3}
            ${v3}    Set Variable    a3
        ELSE
            ${v3}    Set Variable    b3
        END
        ${f4}    Stub Flag
        IF    ${f4}
            ${v4}    Set Variable    a4
        ELSE
            ${v4}    Set Variable    b4
        END
        ${f5}    Stub Flag
        IF    ${f5}
            ${v5}    Set Variable    a5
        ELSE
            ${v5}    Set Variable    b5
        END
        ${f6}    Stub Flag
        IF    ${f6}
            ${v6}    Set Variable    a6
        ELSE
            ${v6}    Set Variable    b6
        END
        ${f7}    Stub Flag
        IF    ${f7}
            ${v7}    Set Variable    a7
        ELSE
            ${v7}    Set Variable    b7
        END
        ${f8}    Stub Flag
        IF    ${f8}
            ${v8}    Set Variable    a8
        ELSE
            ${v8}    Set Variable    b8
        END
        Run Keyword    Step ${color}
    END

F01 Called Keyword With 1 Runtime Branches Then Loop Item
    ${names}    Create List    Blue
    FOR    ${color}    IN    @{names}
        Branchy Keyword 1    ${color}
        Run Keyword    Step ${color}
    END

F02 Called Keyword With 2 Runtime Branches Then Loop Item
    ${names}    Create List    Blue
    FOR    ${color}    IN    @{names}
        Branchy Keyword 2    ${color}
        Run Keyword    Step ${color}
    END

F03 Called Keyword With 3 Runtime Branches Then Loop Item
    ${names}    Create List    Blue
    FOR    ${color}    IN    @{names}
        Branchy Keyword 3    ${color}
        Run Keyword    Step ${color}
    END

F04 Called Keyword With 4 Runtime Branches Then Loop Item
    ${names}    Create List    Blue
    FOR    ${color}    IN    @{names}
        Branchy Keyword 4    ${color}
        Run Keyword    Step ${color}
    END

F06 Called Keyword With 6 Runtime Branches Then Loop Item
    ${names}    Create List    Blue
    FOR    ${color}    IN    @{names}
        Branchy Keyword 6    ${color}
        Run Keyword    Step ${color}
    END

*** Keywords ***
Branchy Keyword 1
    [Arguments]    ${item}
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END

Branchy Keyword 2
    [Arguments]    ${item}
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END
    ${f2}    Stub Flag
    IF    ${f2}
        ${v2}    Set Variable    a2
    ELSE
        ${v2}    Set Variable    b2
    END

Branchy Keyword 3
    [Arguments]    ${item}
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END
    ${f2}    Stub Flag
    IF    ${f2}
        ${v2}    Set Variable    a2
    ELSE
        ${v2}    Set Variable    b2
    END
    ${f3}    Stub Flag
    IF    ${f3}
        ${v3}    Set Variable    a3
    ELSE
        ${v3}    Set Variable    b3
    END

Branchy Keyword 4
    [Arguments]    ${item}
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END
    ${f2}    Stub Flag
    IF    ${f2}
        ${v2}    Set Variable    a2
    ELSE
        ${v2}    Set Variable    b2
    END
    ${f3}    Stub Flag
    IF    ${f3}
        ${v3}    Set Variable    a3
    ELSE
        ${v3}    Set Variable    b3
    END
    ${f4}    Stub Flag
    IF    ${f4}
        ${v4}    Set Variable    a4
    ELSE
        ${v4}    Set Variable    b4
    END

Branchy Keyword 6
    [Arguments]    ${item}
    ${f1}    Stub Flag
    IF    ${f1}
        ${v1}    Set Variable    a1
    ELSE
        ${v1}    Set Variable    b1
    END
    ${f2}    Stub Flag
    IF    ${f2}
        ${v2}    Set Variable    a2
    ELSE
        ${v2}    Set Variable    b2
    END
    ${f3}    Stub Flag
    IF    ${f3}
        ${v3}    Set Variable    a3
    ELSE
        ${v3}    Set Variable    b3
    END
    ${f4}    Stub Flag
    IF    ${f4}
        ${v4}    Set Variable    a4
    ELSE
        ${v4}    Set Variable    b4
    END
    ${f5}    Stub Flag
    IF    ${f5}
        ${v5}    Set Variable    a5
    ELSE
        ${v5}    Set Variable    b5
    END
    ${f6}    Stub Flag
    IF    ${f6}
        ${v6}    Set Variable    a6
    ELSE
        ${v6}    Set Variable    b6
    END

Step Red
    [Arguments]    @{a}    &{k}
    No Operation

Step Blue
    [Arguments]    @{a}    &{k}
    No Operation
