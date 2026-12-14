*** Settings ***
Library    Process
Library    XML
Library    DateTime
Variables    vars.py
*** Test Cases ***
Process Stdout
    ${result}    Run Process    ${PYTHON}    -c    print('Actual Keyword')
    Run Keyword    ${result.stdout}
Process Stdout User Keyword
    ${target}    Read Target From Process
    Run Keyword    ${target}
XML Copy Result
    ${root}    Parse XML    <root><item>Actual Keyword</item></root>
    ${element}    Get Element    ${root}    item
    ${target}    Get Element Text    ${element}
    Run Keyword    ${target}
Date Add Time
    ${target}    Add Time To Date    2024-01-01    1 day    result_format=%Y-%m-%d
    Run Keyword    ${target}
Date Minus Time
    ${target}    Subtract Time From Date    2024-01-03    1 day    result_format=%Y-%m-%d
    Run Keyword    ${target}
Date Reformat Control
    ${target}    Convert Date    2024-01-02    result_format=%Y-%m-%d
    Run Keyword    ${target}
*** Keywords ***
Actual Keyword
    No Operation
2024-01-02
    No Operation
Read Target From Process
    ${result}    Run Process    ${PYTHON}    -c    print('Actual Keyword')
    RETURN    ${result.stdout}
