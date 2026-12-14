*** Settings ***
Library    DateTime
Library    XML
Library    String
Library    Collections
*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    &{data}    Create Dictionary    x=value
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            ${x}    Convert Date    2024-01-02    result_format=%Y-%m-%d
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
