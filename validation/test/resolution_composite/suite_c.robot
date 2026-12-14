*** Settings ***
Library          Collections
Library          OperatingSystem
Resource         res_one.resource
Resource         res_two.resource
Variables        vars.yaml

*** Variables ***
${KIND_C}        Foo
@{IDS_C}         1    2    3

*** Test Cases ***
CC1 Runtime Names In If And While
    ${flag}    Set Variable    go
    ${n}    Set Variable    0
    IF    $flag == 'go'
        Run Keyword    Handle ${KIND_C} Item 1
    END
    WHILE    $n < 2    limit=3
        ${n}    Evaluate    $n + 1
        ${ok}    Evaluate    $flag == 'go'
        Run Keyword    Handle ${KIND_C} Item 2
    END

CC2 Comprehension Unknown Inline And Partly Known Dict
    ${day}    Get Environment Variable    DAY
    ${all}    Evaluate    {k.replace('TOKEN', '${day}'): v for k, v in $KW_ROWS.items()}
    &{vals}    Create Dictionary    a=${UNKNOWN_X}    b=y
    FOR    ${k}    IN    a    b
        ${v}    Get From Dictionary    ${vals}    ${k}
        ${kw}    Get From Dictionary    ${KW_ROWS}    ${k}
        Run Keyword    ${kw}    ${v}
    END

CC3 Reduced List And Deep Loop Nest Known Data
    @{list}    Create List    A    B    C
    IF    $UNKNOWN_FLAG
        Remove Values From List    ${list}    B
    END
    FOR    ${k}    IN    @{list}
        FOR    ${a}    IN    @{IDS_C}
            FOR    ${b}    IN    @{IDS_C}
                FOR    ${c}    IN    @{IDS_C}
                    FOR    ${d}    IN    @{IDS_C}
                        ${kw}    Get From Dictionary    ${KW_TABLE}    ${k}
                        Run Keyword    ${kw}
                        Run Keyword    Handle ${KIND_C} Item ${d}
                    END
                END
            END
        END
    END

CC4 Deep Loop Nest Unknown Type Control
    ${kind}    Get Environment Variable    KIND
    FOR    ${a}    IN    @{IDS_C}
        FOR    ${b}    IN    @{IDS_C}
            FOR    ${c}    IN    @{IDS_C}
                FOR    ${d}    IN    @{IDS_C}
                    Run Keyword    Handle ${kind} Item ${d}
                END
            END
        END
    END

CC5 User Keyword Call In Runtime Branch
    ${state}    Get Environment Variable    STATE
    IF    '${state}' == 'on'
        Helper One    ${KIND_C}    ${RES_KIND}
    END
    Run Keyword    Handle ${KIND_C} Item ${RES_KIND}

CC6 Literal Comprehension Control
    ${all}    Evaluate    {k.replace('TOKEN', 'x'): v for k, v in $KW_ROWS.items()}
    &{vals}    Create Dictionary    a=x    b=y
    FOR    ${k}    IN    a    b
        ${v}    Get From Dictionary    ${vals}    ${k}
        ${kw}    Get From Dictionary    ${KW_ROWS}    ${k}
        Run Keyword    ${kw}    ${v}
    END
