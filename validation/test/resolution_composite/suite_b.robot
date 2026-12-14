*** Settings ***
Library          Collections
Library          OperatingSystem
Resource         res_one.resource
Resource         res_two.resource
Variables        vars.yaml

*** Variables ***
${BASE}          Foo
&{LOOKUP}        a=${BASE}    b=Bar
@{ORDER}         a    b
@{ORDER_IDS}     1    2    3

*** Test Cases ***
CB1 Composed Variables Table In Loop
    FOR    ${key}    IN    @{ORDER}
        Helper One    ${BASE}    ${key}
        IF    '${key}' == 'a'
            Run Keyword    Handle ${LOOKUP}[${key}] Item 1
            ${kw}    Get From Dictionary    ${KW_ROWS}    ${key}
        ELSE
            Run Keyword    Handle ${LOOKUP}[${key}] Item 2
            ${kw}    Get From Dictionary    ${KW_ROWS}    ${key}
        END
        Run Keyword    ${kw}
    END

CB2 Set To Dictionary Unknown Key Known Entry
    &{d}    Create Dictionary    a=Foo
    ${k}    Get Environment Variable    KEY
    Set To Dictionary    ${d}    ${k}    Zed
    Run Keyword    Handle ${d}[a] Item 1

CB3 Set To Dictionary Unknown Key Lookup Control
    &{d}    Create Dictionary    a=Foo
    ${k}    Get Environment Variable    KEY
    Set To Dictionary    ${d}    ${k}    Zed
    Run Keyword    Handle ${d}[${k}] Item 1

CB4 Loop Exit With Statement In If
    FOR    ${id}    IN    @{ORDER_IDS}
        IF    '${id}' == '2'
            Log    stop
            Exit For Loop
        END
        Run Keyword    Handle ${BASE} Item ${id}
    END

CB5 Loop Without Exit Control
    FOR    ${id}    IN    @{ORDER_IDS}
        IF    '${id}' == '2'
            Log    skip
        END
        Run Keyword    Handle ${BASE} Item ${id}
    END
