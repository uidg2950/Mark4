#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:

NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

//- Build node updated to Ubuntu 16
def build_node = 'ctp_build'
String metrics_node = util.metrics_node

// Git - telematics-cm
def devel_branch = (params.DEVEL_BRANCH)? params.DEVEL_BRANCH:'jenkins_working'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Metrics
def build_user = 'uidg4627'
def filter = ''
def stash_name = 'build-properties'
def warnings_only = 'false'

// Declare variables at global level
def checkout_to
def otp_project="otp"
def parsing_rule="ctp"
def project
def properties_file = "${env.JOB_BASE_NAME}.properties"
def workspace

// Project to download
def manifest_project_map = [
    'drt-entry-2.y': ['manifest_project': 'drt',      'target_hw': 'drt-entry'],
    'drt-high-2.y':  ['manifest_project': 'drt',      'target_hw': 'drt-high' ],
    'ford-tcu-2.y':  ['manifest_project': 'ford_tcu', 'target_hw': 'ford-na'  ],
    'didi-chj-1.y':  ['manifest_project': 'didi',     'target_hw': 'didi-chj' ],
]

// In order to save space we're deleting non-daily builds
def mainlineish_list = manifest_project_map.keySet()

// Auxiliar environment variables
def testing_master_jobname="HTP-TEST-WRAPPER"
/*
 *  This list is to look for warning and error messages inside the /logs/target
 *  folder which starts with any of these words.
 */
def packages = [ "conti" ]

// Our base ins the manifest_project_map as we need to categorize the builds
def all_releases = manifest_project_map.keySet()
if(manifest_project_map.containsKey(params.RELEASE_ID))
{
    project = manifest_project_map["${params.RELEASE_ID}"]['manifest_project']
    cas_target_hw = manifest_project_map["${params.RELEASE_ID}"]['target_hw']
} else {
    error "project and cas_target_hw not specified for ${params.RELEASE_ID}"
}

/*
*   stream_map:
*       splitted by nodes, probably one day everithing will be done on the same
*       machine avoiding the uso of multi-purposes build for a single objective
*/
def stream_map = [
    'CTP_Build'         : all_releases,
    'CTP_Test'          : all_releases,
    'CTP_PD_Build'      : all_releases,
    'CTP_PD_Test'       : all_releases,
    'Staging'           : all_releases,
    'Metrics'           : all_releases,
]

/* Set environment for all notes */
def env_list = [
/* From environment */
    "BUILD_LOG_URL=" + env.BUILD_URL,
    "BUILD_NUMBER=" + env.BUILD_NUMBER,
    "JENKINS_HOME=" + env.JENKINS_HOME,
    "JOB_BASE_NAME=" + env.JOB_BASE_NAME,
    "JOB_NAME=" + env.JOB_NAME,
/* From build parameters */
    "BUILD_NOTES=" + params.BUILD_NOTES,
    "OTP_VERSION=" + params.OTP_VERSION,
    "PRODUCT_VERSION=" + params.PRODUCT_VERSION,
    "PUSH_RESULTS=" + params.PUSH_RESULTS,
    "RELEASE_ID=" + params.RELEASE_ID,
    "SEND_TO=" + params.SEND_TO,
    "UPDATE_BANNER=" + params.UPDATE_BANNER,
/* From script */
    "CAS_TARGET_HW=" + cas_target_hw,
    "FILTER=" + filter,
    "OTP_PROJECT=" + otp_project,
    "PACKAGES="+ packages.join(" "),
    "PROJECT=" + project,
    "WARNINGS_ONLY=" + warnings_only,
/* Custom ford values */
    "FORD_EXTERNAL_PROJECT=''",
    "FORD_EXTERNAL_BRANCH=''",
    "FORD_TCU_BASELINE=''",
]

/* Main Execution */
try
{
    /***********************************************/
    stage_name = 'CTP_Build'
    /***********************************************/
    if(currentBuild.result != 'FAILURE' && stream_map[stage_name].contains(params.RELEASE_ID))
    {
        stage("${stage_name}")
        {
            node(build_node)
            {
                workspace = util.get_workspace()
                checkout_to = "${workspace}/.launchers"
                checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])
                env_list.add("WORKSPACE=" + workspace)

                try {
                    withEnv(env_list)
                    {
                        timeout(time: 6, unit: 'HOURS') {
                            sh("bash ${checkout_to}/linux/ctp/${stage_name}.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.PROJECT} ${env.CAS_TARGET_HW} ${env.BUILD_CLOBBER} ${env.UPDATE_BANNER} ${env.PUSH_RESULTS} ${env.BUILD_NUMBER} ${env.BUILD_RPM} ${env.OTP_PROJECT} ${env.OTP_VERSION} ${env.PRODUCT_VERSION}")
                        } /* timeout */
                    } /* withEnv */

                    /* Save artifacts */
                    archiveArtifacts allowEmptyArchive: true, artifacts: '*.patch'
                } finally {
                    /* this records the new BASELINE_NAME */
                    save_environment(workspace, properties_file, stash_name)
                }
            } /* node */
        } /* stage */
    } /* check stage */


    /***********************************************/
    stage_name = 'CTP_Test'
    /***********************************************/
    if(currentBuild.result != 'FAILURE' && stream_map[stage_name].contains(params.RELEASE_ID))
    {
        stage("${stage_name}")
        {
            node(build_node)
            {
                workspace = util.get_workspace()
                checkout_to = "${workspace}/.launchers"
                checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])
                env_list.add("WORKSPACE=" + workspace)

                env_list = update_environment(stash_name, properties_file, env_list)
                withEnv(env_list)
                {
                    daily_testing = "true"
                    /* Deploy images to make them avialable for testing team */
                    sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_DEPLOY.sh ${env.BASELINE_NAME} ${env.BUILD_FILES_URL} ${env.PUSH_RESULTS} ${env.RELEASE_ID} ${env.JOB_BASE_NAME} ${daily_testing}")
                } /* withEnv */
            } /* node */

            /* Start test jobs */
            withEnv(env_list)
            {
                parameter_list = [
                    string(name: 'BASELINE_NAME', value: env.BASELINE_NAME),
                    string(name: 'BUILD_FILES_URL', value: env.BUILD_FILES_URL),
                    string(name: 'CAS_TARGET_HW', value: env.CAS_TARGET_HW),
                    string(name: 'RELEASE_ID', value: env.RELEASE_ID),
                    string(name: 'SEND_TO', value: env.SEND_TO),
                ]

                timeout(time: 6, unit: 'HOURS') {
                    echo "> Trigerring '${testing_master_jobname}' >${parameter_list.toString()}"
                    build job: testing_master_jobname,
                          wait: true,
                        parameters: parameter_list
                } /* timeout */
            } /* withEnv */
        } /* stage */
    } /* check stage */


    /***********************************************/
    stage_name = 'CTP_PD_Build'
    /***********************************************/
    if(currentBuild.result != 'FAILURE' && stream_map[stage_name].contains(params.RELEASE_ID))
    {
        stage("${stage_name}")
        {
            node(build_node)
            {
                workspace = util.get_workspace()
                checkout_to = "${workspace}/.launchers"
                checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])

                /* if this is a ford project, we will use more paramters to download the external code*/
                if(cas_target_hw == "ford-na")
                {
                    env_list = update_list("FORD_EXTERNAL_PROJECT=ssh://buic-scm/ford_g3/manifest", env_list)
                    env_list = update_list("FORD_EXTERNAL_BRANCH=bundle4-int", env_list)
                    env_list = update_list("FORD_TCU_BASELINE=TCU_B4_12.00.014", env_list)
                }

                env_list = update_environment(stash_name, properties_file, env_list)
                try {
                    withEnv(env_list)
                    {
                        timeout(time: 6, unit: 'HOURS') {
                            sh("bash ${checkout_to}/linux/ctp/${stage_name}.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.PROJECT} ${env.CAS_TARGET_HW} ${env.BUILD_CLOBBER} ${env.UPDATE_BANNER} ${env.PUSH_RESULTS} ${env.BUILD_NUMBER} ${env.BUILD_RPM} ${env.OTP_PROJECT} ${env.OTP_VERSION} ${env.PRODUCT_VERSION} ${env.FORD_EXTERNAL_PROJECT} ${env.FORD_EXTERNAL_BRANCH} ${env.FORD_TCU_BASELINE}")
                        } /* timeout */
                    } /* withEnv */

                    /* Save artifacts */
                    archiveArtifacts allowEmptyArchive: true, artifacts: '*.patch'
                }
                finally {
                    /* this records the new BASELINE_NAME */
                    save_environment(workspace, properties_file, stash_name)
                }
            } /* node */
        } /* stage */
    } /* check stage */

    /***********************************************/
    stage_name = 'CTP_PD_Test'
    /***********************************************/
    if(currentBuild.result != 'FAILURE' && stream_map[stage_name].contains(params.RELEASE_ID))
    {
        stage("${stage_name}")
        {
            node(build_node)
            {
                workspace = util.get_workspace()
                checkout_to = "${workspace}/.launchers"
                checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])
                env_list.add("WORKSPACE=" + workspace)

                env_list = update_environment(stash_name, properties_file, env_list)
                withEnv(env_list)
                {
                    daily_testing = "true"
                    /* Deploy images to make them avialable for testing team */
                    sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_DEPLOY.sh ${env.BASELINE_NAME} ${env.BUILD_FILES_URL} ${env.PUSH_RESULTS} ${env.RELEASE_ID} ${env.JOB_BASE_NAME} ${daily_testing}")
                } /* withEnv */
            } /* node */

            /* Start test jobs */
            withEnv(env_list)
            {
                parameter_list = [
                    string(name: 'CAS_TARGET_HW', value: env.CAS_TARGET_HW),
                    string(name: 'RELEASE_ID', value: env.RELEASE_ID),
                    string(name: 'SEND_TO', value: env.SEND_TO),
                    string(name: 'BUILD_FILES_URL', value: env.BUILD_FILES_URL),
                    string(name: 'BASELINE_NAME', value: env.BASELINE_NAME),
                ]

                timeout(time: 6, unit: 'HOURS') {
                    echo "> Trigerring '${testing_master_jobname}' >${parameter_list.toString()}"
                    build job: testing_master_jobname,
                          wait: true,
                          parameters: parameter_list
                } /* timeout */
            } /* withEnv */
        } /* stage */
    } /* check stage */


    /***********************************************/
    stage_name = 'Staging'
    /***********************************************/
    if(currentBuild.result != 'FAILURE' && stream_map[stage_name].contains(params.RELEASE_ID))
    {
        stage("${stage_name}")
        {
            node(build_node)
            {
                workspace = util.get_workspace()
                checkout_to = "${workspace}/.launchers"
                checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])

                env_list = update_environment(stash_name, properties_file, env_list)
                withEnv(env_list)
                {
                    sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_DEPLOY.sh ${env.BASELINE_NAME} ${env.BUILD_FILES_URL} ${env.PUSH_RESULTS} ${env.RELEASE_ID} ${env.JOB_BASE_NAME}")
                } /* withEnv */
            }  /* node */
        } /* stage */
    } /* check stage */
} catch (err) {
    echo err.toString()
    currentBuild.result = 'FAILURE'
    env_list = update_list("BUILD_NOTES=Failed_on_${stage_name}", env_list)
} finally {
    node('master') { env_list = update_environment(stash_name, properties_file, env_list) }
    withEnv(env_list)
    {
        currentBuild.description = "${env.BASELINE_NAME}"
    } /* withEnv */
} /* finally */

/***********************************************/
stage_name = 'Metrics'
/***********************************************/
if(stream_map[stage_name].contains(params.RELEASE_ID))
{
    stage("${stage_name}")
    {
        node(metrics_node)
        {
            try
            {
                workspace = util.get_workspace()
                checkout_to = "${workspace}/.launchers"
                parsing_rule_path = "${checkout_to}/config/parsing/${parsing_rule}"
                build_status = (currentBuild.result == 'FAILURE') ? "failed" : "success"

                checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])

                env_list = update_environment(stash_name, properties_file, env_list)
                env_list.add('BUILD_STATUS=' + build_status)
                env_list = update_list('WORKSPACE=' + workspace, env_list)
                withEnv(env_list)
                {
                    step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule_path, unstableOnWarning: false, useProjectRule: true])

                    // Copy the log_content generated by the console parser
                    node('tp_buic-jenkins-dpk-1'){
                        def baseline_doc_dir="/u01/app/jenkins/documents/${env.RELEASE_ID}/${env.BASELINE_NAME}"
                        def jenkins_log_path="/opt/jenkins/homes/buic-jenkins-dpk-1/jobs/Telematics/jobs/${env.JOB_BASE_NAME}/builds/${env.BUILD_NUMBER}"
                        try {
                            sh("rsync -av ${jenkins_log_path}/log_content.html ${build_user}@${metrics_node}:${baseline_doc_dir}")
                        }
                        catch(Exception err) {
                            echo err.toString()
                            echo "error: retrieval of log_content failed, check the host authentication string"
                        }
                    } /* node */

                    sh("""bash ${checkout_to}/linux/ctp/CTP_Metrics.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.OTP_VERSION} ${env.CAS_TARGET_HW} ${env.BUILD_LOG_URL} ${env.WARNINGS_ONLY} '${env.PACKAGES}' ${env.FILTER}""")
                    sh("""python3 ${checkout_to}/build_email_generator.py ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.BUILD_LOG_URL} ${env.BUILD_FILES_URL} '${env.BUILD_NOTES}' '${env.SEND_TO}' ${env.BUILD_STATUS}""")

                    save_environment(workspace, properties_file, stash_name)
                } /* withEnv */
            } catch (err) {
                echo err.toString()
                currentBuild.result = 'FAILURE'
            } finally {
                step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule_path, unstableOnWarning: false, useProjectRule: true])
            } /* finally */
        } /* node */
    } /* stage */
} /* check stage */
/* End Main Execution */


/*
 * Method definition
 */
def update_list(String element, List env_list)
{
    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    def found = false
    def element_key = element.tokenize('=').getAt(0)
    def element_value = element.tokenize('=').getAt(1)

    for (env in env_list)
    {
        def env_key = env.tokenize('=').getAt(0)
        def env_value = env.tokenize('=').getAt(1)

        if (!found && element_key == env_key )
        {
            found = true
            if(element_value != env_value)
            {
                print "INFO: overwriting list element ${env_key}"
                echo "'${env_value}' --> '${element_value}'"
                env_value = element_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        }
        env_list_clone.add("${env_key}=${env_value}")
    } /* for */

    if (!found ){
        echo "Add new element ${element}"
        env_list_clone.add(element)
    } /* if not updated  */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_list */

def save_environment(String workspace, String properties_file, String stash_name)
{
    // This helps in case the workspace is different for the job
    // e.g: concurrent executions
    if(isUnix()){
    sh("[ -e ./${properties_file} ] || cp -vf ${workspace}/${properties_file} .")
    } else {
        bat("if not exist ${properties_file} copy ${workspace}\\${properties_file}")
    }
    echo "stash includes: ${properties_file}, name: stash_name"
    stash includes: "${properties_file}", name: stash_name
} /* save_environment */

/*
 * Merges the env_list with the contents of the un-stashed properties file
 */
def update_environment(String stash_name, String properties_file, ArrayList env_list)
{
    /* is there a way to get the un-stashed files in a String/List? */
    unstash "${stash_name}"

    /* parse a pseudo properties_map from a file */
    def properties = readFile("${properties_file}").tokenize('\n')

    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    /*
     * Update the values in the environment list with those present in the properties map
     */
    for (environment in env_list)
    {
        def environment_key = environment.tokenize('=').getAt(0)
        def environment_value = environment.tokenize('=').getAt(1)

        for (property in properties)
        {
            def property_key = property.tokenize('=').getAt(0)
            def property_value = property.tokenize('=').getAt(1)

            /* Check for null */
            property_value = property_value ? property_value : ' '

            if (environment_key == property_key && environment_value != property_value)
            {
                echo "INFO: overwriting property ${property_key}"
                echo "'${environment_value}' --> '${property_value}'"
                environment_value = property_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        } /* for properties_map */
        env_list_clone.add("${environment_key}=${environment_value}")
    } /* for env_list */

    /*
     * Now that all values in the environment_list were updated against the properties stored in the stash
     * we shall continue with the new values present on the properties list but not on the environment
     */
    for (property in properties)
    {
        def exists = false
        def property_key = property.tokenize('=').getAt(0)
        def property_value = property.tokenize('=').getAt(1)

        /* Check for null */
        property_value = property_value ? property_value : ' '

        for (environment in env_list)
        {
            def environment_key = environment.tokenize('=').getAt(0)

            /* mark tag as already present */
            if (property_key == environment_key)
            {
                /* TODO: add a break */
                exists = true
            }
        } /* for env_list */

        if (!exists)
        {
            echo "INFO: adding new environment value ${property_key}"
            env_list_clone.add("${property_key}=${property_value}")
        } /* if not updated  */
    } /* for properties_map */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_environment  */
