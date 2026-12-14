*** Settings ***
Library          Collections
Library          OperatingSystem
Resource         res_one.resource
Resource         res_two.resource
Variables        vars.yaml

*** Variables ***
${SUITE_KIND}    Foo
@{SUITE_IDS}     1    2    3

*** Test Cases ***
CA1 File Scope Values After Helper Chain
    Helper One    ${SUITE_KIND}    ${RES_KIND}
    Run Keyword    Handle ${SUITE_KIND} Item ${RES_KIND}
    Run Keyword    Handle ${YAML_CFG}[kind] Item ${SUITE_IDS}[0]
    ${kw}    Set Variable    ${KW_TABLE}[A]
    Run Keyword    ${kw}

CA2 Unknown Assigned After Helper Chain Control
    Helper One    ${SUITE_KIND}    ${RES_KIND}
    Run Keyword    Handle ${SUITE_KIND} Item 1
    ${kind}    Get Environment Variable    KIND
    Run Keyword    Handle ${kind} Item 1

CA3 Nested For If While Try Known Data
    ${kind}    Set Variable    ${SUITE_KIND}
    FOR    ${id}    IN    @{SUITE_IDS}
        IF    '${id}' != '2'
            TRY
                Run Keyword    Handle ${kind} Item ${id}
            EXCEPT
                Log    failed
            END
        ELSE
            ${count}    Set Variable    0
            WHILE    $count < 2    limit=3
                Run Keyword    Handle ${kind} Item 9
                ${count}    Evaluate    $count + 1
            END
        END
    END

CA4 Nested Reassign In If Control
    ${kind}    Set Variable    ${SUITE_KIND}
    FOR    ${id}    IN    @{SUITE_IDS}
        IF    '${id}' == '2'
            ${kind}    Get Environment Variable    KIND
        END
        Run Keyword    Handle ${kind} Item ${id}
    END
